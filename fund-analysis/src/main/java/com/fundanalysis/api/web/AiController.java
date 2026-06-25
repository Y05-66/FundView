package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.api.dto.ChatRequest;
import com.fundanalysis.application.service.AiService;
import com.fundanalysis.infrastructure.ai.DashScopeAdapter;
import com.fundanalysis.infrastructure.persistence.entity.ChatHistoryEntity;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * AI 助手控制器
 *
 * <p>提供智能基金分析助手的 REST 接口，集成通义千问（DashScope）大语言模型，
 * 为用户提供基于 AI 的基金分析问答服务。</p>
 *
 * <p>主要职责：</p>
 * <ul>
 *   <li>SSE 流式聊天：通过 Server-Sent Events 实现逐 token 流式输出，提供实时打字机效果</li>
 *   <li>普通聊天：等待 AI 完整回复后一次性返回</li>
 *   <li>聊天历史管理：查询和清空指定会话的聊天记录</li>
 *   <li>AI 模型管理：查看模型状态、重置模型可用性</li>
 * </ul>
 *
 * <p>认证说明：AI 接口支持可选认证，未登录用户（userId=0）也可使用，
 * 但聊天历史不会持久化关联到具体用户。认证支持两种方式：
 * Authorization Header（普通请求）和 query 参数 token（SSE 场景）。</p>
 *
 * @see AiService AI 聊天业务服务
 * @see DashScopeAdapter 通义千问模型适配器
 */
@Slf4j
@Tag(name = "AI助手", description = "智能基金分析助手")
@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class AiController {

    /** AI 聊天业务服务，负责聊天逻辑和历史记录管理 */
    private final AiService aiService;

    /** 通义千问模型适配器，负责与 DashScope API 通信及模型状态管理 */
    private final DashScopeAdapter dashScopeAdapter;

    /** JWT 密钥配置，用于验证用户身份 */
    @Value("${jwt.secret}")
    private String jwtSecret;

    /** JWT 认证头名称，默认 "Authorization" */
    @Value("${jwt.header:Authorization}")
    private String header;

    /** JWT Token 前缀，默认 "Bearer " */
    @Value("${jwt.prefix:Bearer }")
    private String prefix;

    /** JWT 签名密钥，在初始化时从配置的 jwtSecret 生成 */
    private SecretKey signingKey;

    /**
     * 初始化方法，在 Bean 创建后执行
     * 将配置的 JWT 密钥字符串转换为 HMAC 签名密钥对象
     */
    @PostConstruct
    public void init() {
        this.signingKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * SSE 流式聊天接口
     *
     * <p>通过 Server-Sent Events 实现逐 token 流式输出 AI 回复，前端通过 EventSource 连接。
     * 这种方式提供类似"打字机"的实时输出效果，用户体验更佳。</p>
     *
     * <p>技术说明：</p>
     * <ul>
     *   <li>SSE 基于 HTTP GET 请求，不支持自定义 Header，因此 token 通过 query 参数传递</li>
     *   <li>异步处理：AI 推理在 CompletableFuture 异步线程中执行，不阻塞主线程</li>
     *   <li>超时设置：SSE 连接超时为 120 秒（2 分钟）</li>
     *   <li>结束标记：AI 回复完成后发送 "[DONE]" 标记，前端据此关闭连接</li>
     * </ul>
     *
     * @param message   用户发送的消息内容（必填）
     * @param sessionId 会话 ID，用于维护上下文，默认 "default"
     * @param token     JWT Token（query 参数形式，SSE 场景使用），可选
     * @param authHeader Authorization Header 中的 JWT Token，可选
     * @return SSE 发射器，客户端通过 EventSource 接收流式数据
     */
    @Operation(summary = "流式聊天", description = "SSE 流式返回 AI 回复，逐 token 推送")
    @GetMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(
            @Parameter(description = "用户消息") @RequestParam String message,
            @Parameter(description = "会话ID") @RequestParam(defaultValue = "default") String sessionId,
            @Parameter(description = "JWT Token") @RequestParam(required = false) String token,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        Long userId = resolveUserId(token, authHeader);

        // 创建 SSE 发射器，设置 2 分钟超时
        SseEmitter emitter = new SseEmitter(120_000L);

        // 在异步线程中执行 AI 推理，避免阻塞 Servlet 线程
        CompletableFuture.runAsync(() -> {
            try {
                aiService.chatStream(userId, message, sessionId,
                        // onToken 回调：每生成一个 token 就推送给前端
                        t -> {
                            try {
                                emitter.send(SseEmitter.event()
                                        .data(t, MediaType.TEXT_PLAIN));
                            } catch (IOException e) {
                                log.warn("SSE 发送失败", e);
                            }
                        },
                        // onComplete 回调：AI 回复完成，发送结束标记并关闭连接
                        () -> {
                            try {
                                emitter.send(SseEmitter.event()
                                        .data("[DONE]", MediaType.TEXT_PLAIN));
                                emitter.complete();
                            } catch (IOException e) {
                                log.warn("SSE 完成发送失败", e);
                            }
                        },
                        // onError 回调：AI 处理出错，发送错误提示并关闭连接
                        error -> {
                            log.error("AI 聊天流式处理失败", error);
                            try {
                                emitter.send(SseEmitter.event()
                                        .data("抱歉，AI 服务暂时不可用，请稍后再试。", MediaType.TEXT_PLAIN));
                                emitter.send(SseEmitter.event()
                                        .data("[DONE]", MediaType.TEXT_PLAIN));
                                emitter.complete();
                            } catch (IOException e) {
                                emitter.completeWithError(e);
                            }
                        }
                );
            } catch (Exception e) {
                log.error("流式聊天异常", e);
                emitter.completeWithError(e);
            }
        });

        // 注册超时和错误回调，用于日志记录
        emitter.onTimeout(() -> log.warn("SSE 超时"));
        emitter.onError(e -> log.warn("SSE 错误", e));

        return emitter;
    }

    /**
     * 非流式聊天接口
     *
     * <p>发送消息并等待 AI 生成完整回复后一次性返回。适用于不需要实时流式输出的场景。
     * 相比流式接口，实现更简单，但用户需要等待较长的响应时间。</p>
     *
     * @param request    聊天请求，包含消息内容和会话 ID
     * @param authHeader Authorization Header 中的 JWT Token，可选
     * @return AI 的完整回复文本
     */
    @Operation(summary = "聊天", description = "发送消息获取 AI 完整回复")
    @PostMapping("/chat")
    public ApiResponse<String> chat(
            @jakarta.validation.Valid @RequestBody ChatRequest request,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        Long userId = resolveUserId(null, authHeader);
        String reply = aiService.chat(userId, request.message(), request.sessionId());
        return ApiResponse.ok(reply);
    }

    /**
     * 获取聊天历史记录
     *
     * <p>查询指定会话的聊天记录，按时间倒序返回。每条记录包含用户消息和 AI 回复。
     * 未登录用户（userId=0）无法查询到历史记录。</p>
     *
     * @param sessionId 会话 ID，默认 "default"
     * @param limit     返回的最大记录条数，默认 50
     * @param authHeader Authorization Header 中的 JWT Token，可选
     * @return 聊天历史记录列表
     */
    @Operation(summary = "获取聊天历史", description = "获取指定会话的聊天记录")
    @GetMapping("/history")
    public ApiResponse<List<ChatHistoryEntity>> getHistory(
            @Parameter(description = "会话ID") @RequestParam(defaultValue = "default") String sessionId,
            @Parameter(description = "返回条数") @RequestParam(defaultValue = "50") int limit,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        Long userId = resolveUserId(null, authHeader);
        return ApiResponse.ok(aiService.getHistory(userId, sessionId, limit));
    }

    /**
     * 清空聊天历史记录
     *
     * <p>删除指定会话的所有聊天记录。用于用户希望重新开始对话或清理历史数据。</p>
     *
     * @param sessionId 会话 ID，默认 "default"
     * @param authHeader Authorization Header 中的 JWT Token，可选
     * @return 操作结果
     */
    @Operation(summary = "清空聊天历史", description = "清空指定会话的聊天记录")
    @DeleteMapping("/history")
    public ApiResponse<Void> clearHistory(
            @Parameter(description = "会话ID") @RequestParam(defaultValue = "default") String sessionId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        Long userId = resolveUserId(null, authHeader);
        aiService.clearHistory(userId, sessionId);
        return ApiResponse.ok(null);
    }

    /**
     * 获取 AI 模型状态信息
     *
     * <p>查看当前 AI 服务的运行状态，包括：</p>
     * <ul>
     *   <li>当前正在使用的模型名称</li>
     *   <li>所有可用的模型列表</li>
     *   <li>各模型的可用状态（正常/限流/不可用）</li>
     * </ul>
     *
     * @return 模型状态信息 Map
     */
    @Operation(summary = "获取模型状态", description = "查看当前使用的 AI 模型及各模型状态")
    @GetMapping("/models/status")
    public ApiResponse<Map<String, Object>> getModelStatus() {
        return ApiResponse.ok(dashScopeAdapter.getModelStatus());
    }

    /**
     * 切换 AI 模型
     *
     * <p>手动切换当前使用的 AI 模型。模型名称必须在已配置的模型列表中。</p>
     *
     * @param modelName 目标模型名称
     * @return 切换结果，包含当前模型信息
     */
    @Operation(summary = "切换模型", description = "手动切换当前使用的 AI 模型")
    @PostMapping("/models/switch")
    public ApiResponse<Map<String, Object>> switchModel(
            @Parameter(description = "目标模型名称") @RequestParam String modelName) {
        try {
            return ApiResponse.ok(dashScopeAdapter.switchModel(modelName));
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    /**
     * 重置所有 AI 模型状态
     *
     * <p>将所有 AI 模型重置为可用状态。当模型因限流或错误被标记为不可用后，
     * 管理员可通过此接口手动恢复模型可用性。</p>
     *
     * @return 操作结果
     */
    @Operation(summary = "重置模型状态", description = "重置所有 AI 模型为可用状态")
    @PostMapping("/models/reset")
    public ApiResponse<Void> resetModels() {
        dashScopeAdapter.resetAllModels();
        return ApiResponse.ok(null);
    }

    /**
     * 从 JWT Token 解析用户 ID
     *
     * <p>支持两种 Token 传递方式：</p>
     * <ol>
     *   <li>query 参数 token：用于 SSE 场景（浏览器 EventSource 不支持自定义 Header）</li>
     *   <li>Authorization Header：用于普通 HTTP 请求</li>
     * </ol>
     *
     * <p>优先使用 query 参数中的 token。解析失败或未提供 token 时返回 0L（表示未登录用户）。</p>
     *
     * @param queryToken query 参数中的 JWT Token（SSE 场景使用）
     * @param authHeader Authorization Header 中的完整认证字符串（如 "Bearer xxx"）
     * @return 用户 ID，未登录时返回 0L
     */
    private Long resolveUserId(String queryToken, String authHeader) {
        String token = null;

        // 优先从 query 参数获取（SSE 场景，浏览器 EventSource 无法设置自定义 Header）
        if (queryToken != null && !queryToken.isBlank()) {
            token = queryToken;
        }
        // 其次从 Authorization Header 获取（普通 HTTP 请求场景）
        else if (authHeader != null && authHeader.startsWith(prefix)) {
            token = authHeader.substring(prefix.length());
        }

        // 未提供 token，返回 0L 表示匿名用户
        if (token == null) {
            return 0L;
        }

        // 使用 JJWT 库解析和验证 JWT Token
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            // JWT 的 subject 字段存储用户 ID
            String subject = claims.getSubject();
            return subject != null ? Long.parseLong(subject) : 0L;
        } catch (Exception e) {
            log.warn("JWT 解析失败: {}", e.getMessage());
            return 0L;
        }
    }
}
