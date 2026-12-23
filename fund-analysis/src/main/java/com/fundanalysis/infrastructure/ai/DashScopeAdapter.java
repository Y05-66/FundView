package com.fundanalysis.infrastructure.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundanalysis.application.port.AiPort;
import com.fundanalysis.domain.model.ChatMessage;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import okhttp3.sse.EventSource;
import okhttp3.sse.EventSourceListener;
import okhttp3.sse.EventSources;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 阿里云百炼平台（DashScope）AI 适配器。
 * <p>
 * 本类是 {@link AiPort} 出站端口的基础设施层实现，负责与阿里云百炼大模型服务平台进行通信，
 * 提供同步聊天（chat）和流式聊天（chatStream）两种调用方式。
 * </p>
 * <p>
 * 核心能力：
 * <ul>
 *   <li>多模型自动切换：支持配置主模型和多个备用模型，当主模型不可用时自动切换到备用模型</li>
 *   <li>额度检测与限流保护：通过 HTTP 状态码和错误信息识别额度不足/限流场景，自动标记不可用模型</li>
 *   <li>模型状态管理：记录每个模型的连续失败次数，连续失败3次后标记为不可用，30分钟后自动重试</li>
 *   <li>SSE 流式响应：基于 OkHttp 的 EventSource 实现服务端推送事件（SSE）流式聊天</li>
 * </ul>
 * </p>
 * <p>
 * 依赖配置项：
 * <ul>
 *   <li>{@code ai.api-key} - 百炼平台 API 密钥</li>
 *   <li>{@code ai.model} - 主模型名称，默认 qwen-turbo</li>
 *   <li>{@code ai.fallback-models} - 备用模型列表，逗号分隔</li>
 *   <li>{@code ai.base-url} - API 基础地址</li>
 * </ul>
 * </p>
 *
 * @see AiPort
 * @see ChatMessage
 */
@Slf4j
@Component
public class DashScopeAdapter implements AiPort {

    /** 百炼平台 API 密钥，通过配置项 ai.api-key 注入 */
    @Value("${ai.api-key}")
    private String apiKey;

    /** 主模型名称，默认为 qwen-turbo，通过配置项 ai.model 注入 */
    @Value("${ai.model:qwen-turbo}")
    private String primaryModel;

    /** 备用模型列表（逗号分隔），当主模型不可用时依次尝试 */
    @Value("${ai.fallback-models:qwen-plus,qwen-long,qwen-turbo-latest}")
    private String fallbackModels;

    /** 视觉模型名称，用于图片识别（截图导入等场景） */
    @Value("${ai.vision-model:qwen-vl-plus}")
    private String visionModel;

    /** 百炼平台 API 基础地址，兼容 OpenAI 接口格式 */
    @Value("${ai.base-url:https://dashscope.aliyuncs.com/compatible-mode/v1}")
    private String baseUrl;

    /** Jackson JSON 序列化/反序列化器 */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * OkHttp 客户端实例，用于发送 HTTP 请求。
     * 超时设置：连接超时30秒、读取超时120秒（AI生成可能较慢）、写入超时30秒
     */
    private final OkHttpClient httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build();

    /** 按优先级排列的模型列表，第一个为主模型，后续为备用模型 */
    private List<String> modelList = new ArrayList<>();

    /** 当前正在使用的模型在 modelList 中的索引，通过 AtomicInteger 保证线程安全 */
    private final AtomicInteger currentModelIndex = new AtomicInteger(0);

    /** 模型状态映射表，key 为模型名称，value 为该模型的运行状态信息（线程安全） */
    private final ConcurrentHashMap<String, ModelStatus> modelStatusMap = new ConcurrentHashMap<>();

    /**
     * 模型运行状态内部类，用于追踪每个模型的健康状况。
     * <p>
     * 状态判断逻辑：
     * <ul>
     *   <li>连续失败3次后标记为不可用（available=false）</li>
     *   <li>不可用30分钟后自动进入重试状态</li>
     *   <li>成功调用后重置连续失败计数并恢复可用状态</li>
     * </ul>
     * </p>
     */
    private static class ModelStatus {
        /** 模型是否可用，volatile 保证多线程可见性 */
        volatile boolean available = true;
        /** 最近一次失败的时间戳（毫秒） */
        volatile long lastFailTime = 0;
        /** 连续失败次数，成功后重置为0（使用 AtomicInteger 保证原子性） */
        final java.util.concurrent.atomic.AtomicInteger consecutiveFails = new java.util.concurrent.atomic.AtomicInteger(0);

        /** 不可用模型的重试间隔：30分钟（毫秒） */
        private static final long RETRY_INTERVAL_MS = 30 * 60 * 1000;

        /**
         * 记录一次调用失败。连续失败达到3次后将模型标记为不可用。
         */
        void recordFail() {
            int fails = consecutiveFails.incrementAndGet();
            lastFailTime = System.currentTimeMillis();
            if (fails >= 3) {
                available = false;
                log.warn("模型连续失败{}次，标记为不可用", fails);
            }
        }

        /**
         * 记录一次调用成功，重置连续失败计数并恢复模型可用状态。
         */
        void recordSuccess() {
            consecutiveFails.set(0);
            available = true;
        }

        /**
         * 判断该模型当前是否应该被重试。
         * <p>
         * 判断规则：
         * <ul>
         *   <li>如果模型可用，直接返回 true</li>
         *   <li>如果模型不可用，检查距离上次失败是否已超过30分钟，超过则允许重试</li>
         * </ul>
         *
         * @return true 表示可以尝试使用该模型，false 表示应跳过
         */
        boolean shouldRetry() {
            if (available) return true;
            return System.currentTimeMillis() - lastFailTime > RETRY_INTERVAL_MS;
        }
    }

    /**
     * Bean 初始化后执行，解析配置的模型列表并初始化所有模型状态。
     * <p>
     * 执行流程：
     * <ol>
     *   <li>将主模型加入列表</li>
     *   <li>解析备用模型配置（逗号分隔），去重后加入列表</li>
     *   <li>为每个模型创建初始状态（可用）</li>
     * </ol>
     */
    @PostConstruct
    public void init() {
        // 将主模型作为列表第一个元素
        modelList.add(primaryModel);
        // 解析备用模型配置，过滤空值和与主模型重复的项
        if (fallbackModels != null && !fallbackModels.isBlank()) {
            for (String m : fallbackModels.split(",")) {
                String trimmed = m.trim();
                if (!trimmed.isEmpty() && !trimmed.equals(primaryModel)) {
                    modelList.add(trimmed);
                }
            }
        }

        // 为每个模型初始化状态对象，默认均为可用
        for (String m : modelList) {
            modelStatusMap.put(m, new ModelStatus());
        }

        log.info("AI 模型列表初始化完成: {}", modelList);
    }

    /**
     * 获取当前应使用的最佳可用模型。
     * <p>
     * 采用轮询策略：从当前索引位置开始，依次检查每个模型是否可用（shouldRetry），
     * 返回第一个可用的模型。如果所有模型都不可用，则强制重置主模型并使用。
     * </p>
     *
     * @return 当前应使用的模型名称
     */
    private String getCurrentModel() {
        // 从当前索引开始，轮询查找第一个可用模型
        for (int i = 0; i < modelList.size(); i++) {
            int index = (currentModelIndex.get() + i) % modelList.size();
            String model = modelList.get(index);
            ModelStatus status = modelStatusMap.get(model);

            if (status != null && status.shouldRetry()) {
                currentModelIndex.set(index);
                return model;
            }
        }

        // 兜底策略：所有模型都不可用时，强制重置主模型（避免系统完全不可用）
        log.warn("所有模型都不可用，重置使用主模型: {}", primaryModel);
        modelStatusMap.get(primaryModel).consecutiveFails.set(0);
        modelStatusMap.get(primaryModel).available = true;
        currentModelIndex.set(0);
        return primaryModel;
    }

    /**
     * 记录指定模型的调用成功，重置其连续失败计数。
     *
     * @param model 模型名称
     */
    private void recordSuccess(String model) {
        ModelStatus status = modelStatusMap.get(model);
        if (status != null) {
            status.recordSuccess();
        }
    }

    /**
     * 记录模型调用失败，并判断是否需要切换到其他模型。
     * <p>
     * 切换条件（以下任一满足即切换）：
     * <ul>
     *   <li>HTTP 429 状态码（请求过多/限流）</li>
     *   <li>HTTP 402 状态码（需要付费/额度不足）</li>
     *   <li>错误信息包含额度不足、限流相关关键词（中英文）</li>
     * </ul>
     * 对于其他错误，仅记录失败次数，不立即切换。
     * </p>
     *
     * @param model    当前模型名称
     * @param httpCode HTTP 响应状态码
     * @param errorMsg 错误响应体内容
     * @return true 表示需要切换模型，false 表示不需要
     */
    private boolean shouldSwitchModel(String model, int httpCode, String errorMsg) {
        // 额度不足或请求过多的错误码
        if (httpCode == 429 || httpCode == 402 ||
            (errorMsg != null && (
                errorMsg.contains("insufficient_quota") ||
                errorMsg.contains("quota") ||
                errorMsg.contains("balance") ||
                errorMsg.contains("余额") ||
                errorMsg.contains("额度") ||
                errorMsg.contains("throttling") ||
                errorMsg.contains("rate_limit")
            ))) {
            log.warn("模型 {} 额度不足或被限流: {} {}", model, httpCode, errorMsg);
            ModelStatus status = modelStatusMap.get(model);
            if (status != null) {
                status.available = false;
                status.lastFailTime = System.currentTimeMillis();
            }
            return true;
        }

        // 其他错误也算失败，但不立即切换
        ModelStatus status = modelStatusMap.get(model);
        if (status != null) {
            status.recordFail();
        }
        return false;
    }

    /**
     * 同步聊天接口实现。向 AI 模型发送消息列表并返回完整回复文本。
     * <p>
     * 具备自动重试和模型切换能力：当当前模型调用失败（额度不足或限流）时，
     * 自动切换到下一个可用模型重试，最多尝试所有模型各一次。
     * </p>
     *
     * @param messages 聊天消息列表，包含角色（system/user/assistant）和内容
     * @return AI 模型的回复文本
     * @throws RuntimeException 所有模型都不可用时抛出
     */
    @Override
    public String chat(List<ChatMessage> messages) {
        Exception lastException = null;

        // 尝试所有模型
        for (int attempt = 0; attempt < modelList.size(); attempt++) {
            String model = getCurrentModel();
            try {
                log.info("使用模型 {} 进行聊天 (尝试 {}/{})", model, attempt + 1, modelList.size());
                String result = doChat(messages, model);
                recordSuccess(model);
                return result;
            } catch (AiQuotaException e) {
                log.warn("模型 {} 额度不足，切换到下一个模型", model);
                lastException = e;
                // 切换到下一个模型
                currentModelIndex.set((currentModelIndex.get() + 1) % modelList.size());
            } catch (Exception e) {
                lastException = e;
                if (shouldSwitchModel(model, 0, e.getMessage())) {
                    currentModelIndex.set((currentModelIndex.get() + 1) % modelList.size());
                } else {
                    throw e;
                }
            }
        }

        throw new RuntimeException("所有 AI 模型都不可用", lastException);
    }

    /**
     * 使用视觉模型识别图片内容（用于截图导入等场景）
     *
     * @param imageBase64 图片数据，支持完整 data URL（如 data:image/jpeg;base64,xxxx）或裸 base64
     * @param prompt      识别提示词
     * @return AI 模型的回复文本
     */
    public String chatWithVision(String imageBase64, String prompt) {
        // 前端上传的原生 data URL 带有真实 MIME 类型（JPEG/PNG），
        // 若已被剥掉前缀则按标准的 JPEG 兼容格式（模型通常支持 img/png、img/jpg），默认补 PNG 前缀
        String dataUrl;
        if (imageBase64 != null && imageBase64.startsWith("data:")) {
            dataUrl = imageBase64;
        } else {
            dataUrl = "data:image/png;base64," + imageBase64;
        }

        ChatMessage visionMsg = ChatMessage.withImage("user", prompt, dataUrl);
        List<ChatMessage> messages = List.of(visionMsg);

        log.info("使用视觉模型 {} 进行图片识别", visionModel);
        try {
            return doChat(messages, visionModel);
        } catch (Exception e) {
            log.error("视觉模型调用失败: {}", e.getMessage());
            throw new RuntimeException("图片识别失败: " + e.getMessage(), e);
        }
    }

    /**
     * 执行实际的同步聊天 HTTP 请求。
     * <p>
     * 调用流程：
     * <ol>
     *   <li>构建请求体（OpenAI 兼容格式）</li>
     *   <li>发送 POST 请求到 /chat/completions 端点</li>
     *   <li>解析 JSON 响应，提取 choices[0].message.content 字段</li>
     *   <li>如果返回非成功状态码，判断是否需要切换模型</li>
     * </ol>
     *
     * @param messages 聊天消息列表
     * @param model    要使用的模型名称
     * @return AI 模型的回复文本
     * @throws AiQuotaException 额度不足时抛出，触发模型切换
     * @throws RuntimeException 其他调用失败
     */
    private String doChat(List<ChatMessage> messages, String model) {
        try {
            Map<String, Object> body = buildRequestBody(messages, model, false);
            String json = objectMapper.writeValueAsString(body);

            Request request = new Request.Builder()
                    .url(baseUrl + "/chat/completions")
                    .addHeader("Authorization", "Bearer " + apiKey)
                    .addHeader("Content-Type", "application/json")
                    .post(RequestBody.create(json, MediaType.parse("application/json")))
                    .build();

            try (Response response = httpClient.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    String errorBody = response.body() != null ? response.body().string() : "unknown";
                    int code = response.code();

                    if (shouldSwitchModel(model, code, errorBody)) {
                        throw new AiQuotaException("AI 服务额度不足: " + code);
                    }

                    log.error("AI API 调用失败: {} {}", code, errorBody);
                    throw new RuntimeException("AI 服务调用失败: " + code);
                }

                String responseBody = response.body().string();
                JsonNode root = objectMapper.readTree(responseBody);
                return root.path("choices").path(0).path("message").path("content").asText();
            }
        } catch (AiQuotaException e) {
            throw e;
        } catch (IOException e) {
            log.error("AI API 调用异常", e);
            throw new RuntimeException("AI 服务调用异常: " + e.getMessage(), e);
        }
    }

    /**
     * 流式聊天接口实现。通过 SSE（Server-Sent Events）接收 AI 模型的流式输出。
     * <p>
     * 每生成一个 token（文本片段）就通过 onToken 回调通知调用方，实现打字机效果。
     * 当前模型额度不足时会自动切换到备用模型重试一次。
     * </p>
     *
     * @param messages   聊天消息列表
     * @param onToken    每接收到一个 token 时的回调，参数为 token 文本
     * @param onComplete 流式输出完成时的回调
     * @param onError    发生错误时的回调，参数为异常对象
     */
    @Override
    public void chatStream(List<ChatMessage> messages, Consumer<String> onToken, Runnable onComplete, Consumer<Throwable> onError) {
        String model = getCurrentModel();
        log.info("使用模型 {} 进行流式聊天", model);

        try {
            doChatStream(messages, model, onToken, onComplete, onError);
        } catch (AiQuotaException e) {
            log.warn("模型 {} 额度不足，尝试切换模型", model);
            // 尝试下一个模型
            currentModelIndex.set((currentModelIndex.get() + 1) % modelList.size());
            String nextModel = getCurrentModel();

            try {
                log.info("切换到模型 {} 重试流式聊天", nextModel);
                doChatStream(messages, nextModel, onToken, onComplete, onError);
            } catch (Exception ex) {
                onError.accept(ex);
            }
        }
    }

    /**
     * 执行实际的流式聊天 SSE 请求。
     * <p>
     * 使用 OkHttp 的 EventSource 实现 SSE 连接：
     * <ul>
     *   <li>onEvent：接收每个 SSE 事件，解析 JSON 提取 delta.content 字段</li>
     *   <li>当收到 "[DONE]" 数据时表示流式输出结束</li>
     *   <li>onFailure：处理连接失败或 HTTP 错误</li>
     *   <li>onClosed：连接正常关闭时触发完成回调</li>
     * </ul>
     * </p>
     *
     * @param messages   聊天消息列表
     * @param model      要使用的模型名称
     * @param onToken    token 回调
     * @param onComplete 完成回调
     * @param onError    错误回调
     */
    private void doChatStream(List<ChatMessage> messages, String model,
                              Consumer<String> onToken, Runnable onComplete, Consumer<Throwable> onError) {
        try {
            Map<String, Object> body = buildRequestBody(messages, model, true);
            String json = objectMapper.writeValueAsString(body);

            Request request = new Request.Builder()
                    .url(baseUrl + "/chat/completions")
                    .addHeader("Authorization", "Bearer " + apiKey)
                    .addHeader("Content-Type", "application/json")
                    .post(RequestBody.create(json, MediaType.parse("application/json")))
                    .build();

            EventSource.Factory factory = EventSources.createFactory(httpClient);

            final String finalModel = model;
            // Guards to ensure onComplete/onError are invoked at most once,
            // preventing duplicate callbacks from onEvent [DONE] + onClosed, etc.
            final AtomicBoolean completeGuard = new AtomicBoolean(false);
            final AtomicBoolean errorGuard = new AtomicBoolean(false);
            // 追踪是否收到 [DONE] 信号，避免在连接异常断开时错误标记模型为健康
            final AtomicBoolean doneReceived = new AtomicBoolean(false);

            factory.newEventSource(request, new EventSourceListener() {
                @Override
                public void onEvent(EventSource eventSource, String id, String type, String data) {
                    if ("[DONE]".equals(data)) {
                        doneReceived.set(true);
                        recordSuccess(finalModel);
                        if (completeGuard.compareAndSet(false, true)) {
                            onComplete.run();
                        }
                        return;
                    }

                    try {
                        JsonNode root = objectMapper.readTree(data);

                        // 检查是否有错误
                        JsonNode error = root.path("error");
                        if (!error.isMissingNode()) {
                            String errorMsg = error.path("message").asText("");
                            String errorCode = error.path("code").asText("");
                            log.error("流式响应错误: {} {}", errorCode, errorMsg);

                            if (shouldSwitchModel(finalModel, 0, errorMsg)) {
                                eventSource.cancel();
                                throw new AiQuotaException("AI 服务额度不足: " + errorMsg);
                            }
                            if (errorGuard.compareAndSet(false, true)) {
                                onError.accept(new RuntimeException("AI 服务错误: " + errorMsg));
                            }
                            return;
                        }

                        JsonNode delta = root.path("choices").path(0).path("delta");
                        String content = delta.path("content").asText("");
                        if (!content.isEmpty()) {
                            onToken.accept(content);
                        }
                    } catch (AiQuotaException e) {
                        throw e;
                    } catch (Exception e) {
                        log.warn("解析流式响应失败: {}", data, e);
                    }
                }

                @Override
                public void onFailure(EventSource eventSource, Throwable t, Response response) {
                    if (t instanceof AiQuotaException) {
                        if (errorGuard.compareAndSet(false, true)) {
                            onError.accept(t);
                        }
                        return;
                    }

                    if (t != null) {
                        log.error("SSE 流式连接失败", t);
                        if (errorGuard.compareAndSet(false, true)) {
                            onError.accept(t);
                        }
                    } else if (response != null) {
                        log.error("SSE 流式响应失败: {}", response.code());
                        if (errorGuard.compareAndSet(false, true)) {
                            onError.accept(new RuntimeException("AI 服务响应失败: " + response.code()));
                        }
                    }
                }

                @Override
                public void onClosed(EventSource eventSource) {
                    // 只有在正常收到 [DONE] 信号时才标记模型为健康
                    // 如果连接异常断开（未收到 [DONE]），不重置 consecutiveFails 计数
                    if (doneReceived.get()) {
                        recordSuccess(finalModel);
                    } else {
                        log.warn("SSE 连接异常断开，未收到 [DONE] 信号, model={}", finalModel);
                    }
                    if (completeGuard.compareAndSet(false, true)) {
                        onComplete.run();
                    }
                }
            });

        } catch (Exception e) {
            log.error("启动流式聊天失败", e);
            onError.accept(e);
        }
    }

    /**
     * 构建 AI 聊天请求体（OpenAI 兼容格式）。
     * <p>
     * 请求体结构：
     * <pre>
     * {
     *   "model": "模型名称",
     *   "messages": [{"role": "user", "content": "..."}],
     *   "stream": true/false,
     *   "stream_options": {"include_usage": true}  // 仅流式模式
     * }
     * </pre>
     *
     * @param messages 聊天消息列表，每条消息包含 role（角色）和 content（内容）
     * @param model    模型名称
     * @param stream   是否为流式模式
     * @return 构建好的请求体 Map 对象
     */
    private Map<String, Object> buildRequestBody(List<ChatMessage> messages, String model, boolean stream) {
        List<Map<String, Object>> messageList = messages.stream()
                .map(m -> {
                    Map<String, Object> msg = new HashMap<>();
                    msg.put("role", m.role());
                    if (m.isMultimodal()) {
                        // 多模态消息：content 为数组格式
                        List<Map<String, Object>> contentParts = new ArrayList<>();
                        for (ChatMessage.ContentPart part : m.parts()) {
                            Map<String, Object> partMap = new HashMap<>();
                            partMap.put("type", part.type());
                            if ("text".equals(part.type())) {
                                partMap.put("text", part.text());
                            } else if ("image_url".equals(part.type())) {
                                partMap.put("image_url", Map.of("url", part.imageUrl()));
                            }
                            contentParts.add(partMap);
                        }
                        msg.put("content", contentParts);
                    } else {
                        // 纯文本消息
                        msg.put("content", m.content());
                    }
                    return msg;
                })
                .collect(Collectors.toList());

        Map<String, Object> body = new HashMap<>();
        body.put("model", model);
        body.put("messages", messageList);
        body.put("stream", stream);

        if (stream) {
            body.put("stream_options", Map.of("include_usage", true));
        }

        return body;
    }

    /**
     * 获取所有模型的运行状态信息，用于 API 接口返回或运维监控。
     * <p>
     * 返回结构：
     * <pre>
     * {
     *   "currentModel": "当前使用的模型名",
     *   "allModels": ["模型1", "模型2", ...],
     *   "modelDetails": {
     *     "模型1": {"available": true, "consecutiveFails": 0, "lastFailTime": 0},
     *     ...
     *   }
     * }
     * </pre>
     *
     * @return 包含模型状态详情的 Map 对象
     */
    public Map<String, Object> getModelStatus() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("currentModel", getCurrentModel());
        status.put("allModels", modelList);

        Map<String, Object> modelDetails = new LinkedHashMap<>();
        for (String m : modelList) {
            ModelStatus ms = modelStatusMap.get(m);
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("available", ms != null ? ms.available : false);
            detail.put("consecutiveFails", ms != null ? ms.consecutiveFails.get() : 0);
            detail.put("lastFailTime", ms != null ? ms.lastFailTime : 0);
            modelDetails.put(m, detail);
        }
        status.put("modelDetails", modelDetails);

        return status;
    }

    /**
     * 手动切换到指定模型。
     * <p>
     * 验证目标模型是否在已配置的模型列表中，如果存在则将当前模型索引切换到该模型。
     * </p>
     *
     * @param modelName 目标模型名称
     * @return 切换结果信息 Map，包含 success、currentModel、message 字段
     * @throws IllegalArgumentException 模型名称不在已配置列表中时抛出
     */
    public Map<String, Object> switchModel(String modelName) {
        int targetIndex = -1;
        for (int i = 0; i < modelList.size(); i++) {
            if (modelList.get(i).equals(modelName)) {
                targetIndex = i;
                break;
            }
        }

        if (targetIndex == -1) {
            throw new IllegalArgumentException("不支持的模型: " + modelName + "，可选模型: " + modelList);
        }

        currentModelIndex.set(targetIndex);
        log.info("手动切换模型到: {}", modelName);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("currentModel", modelName);
        result.put("message", "已切换到模型: " + modelName);
        return result;
    }

    /**
     * 重置所有模型的状态为初始可用状态，用于运维手动恢复。
     * <p>
     * 重置操作：清除连续失败计数、恢复可用标志、清空失败时间戳、
     * 将当前模型索引重置为0（回到主模型）。
     * </p>
     */
    public void resetAllModels() {
        for (ModelStatus status : modelStatusMap.values()) {
            status.consecutiveFails.set(0);
            status.available = true;
            status.lastFailTime = 0;
        }
        currentModelIndex.set(0);
        log.info("所有模型状态已重置");
    }

    /**
     * 自定义运行时异常：AI 服务额度不足或被限流。
     * <p>
     * 当检测到 HTTP 429/402 状态码或错误信息中包含额度相关关键词时抛出，
     * 用于触发模型自动切换逻辑。
     * </p>
     */
    private static class AiQuotaException extends RuntimeException {
        public AiQuotaException(String message) {
            super(message);
        }
    }
}