package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.application.port.AiPort;
import com.fundanalysis.config.FundAnalysisProperties;
import com.fundanalysis.domain.model.ChatMessage;
import com.fundanalysis.infrastructure.persistence.entity.ChatHistoryEntity;
import com.fundanalysis.infrastructure.dataprovider.TiantianFundDataSourceAdapter;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.mapper.ChatHistoryMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 智能助手服务
 * <p>
 * 提供基于大语言模型的基金智能问答服务，支持用户通过自然语言询问基金相关问题。
 * 主要职责包括：
 * <ul>
 *   <li>非流式聊天：一次性返回完整的AI回复</li>
 *   <li>流式聊天：逐token返回AI回复，实现打字机效果</li>
 *   <li>聊天历史管理：保存和查询聊天记录，支持会话隔离</li>
 *   <li>基金数据上下文注入：当用户消息中提到基金代码时，自动查询基金数据并注入到AI的上下文中</li>
 * </ul>
 * <p>
 * 通过 {@link AiPort} 接口与底层AI模型交互，支持灵活切换不同的AI提供商。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiService {

    /** AI 适配器端口（负责与底层AI模型通信） */
    private final AiPort aiPort;
    /** 聊天历史 Mapper */
    private final ChatHistoryMapper chatHistoryMapper;
    /** 基金信息 Mapper（用于查询基金上下文数据） */
    private final FundInfoMapper fundInfoMapper;
    /** 基金净值 Mapper（用于查询最新净值上下文数据） */
    private final FundNavMapper fundNavMapper;
    /** 天天基金数据源适配器（用于获取实时行情数据注入AI上下文） */
    private final TiantianFundDataSourceAdapter dataSourceAdapter;
    /** 外部配置（AI 市场关键词等，代码不写死业务数据） */
    private final FundAnalysisProperties fundAnalysisProperties;

    /** AI 系统提示词（从配置文件读取） */
    @Value("${ai.system-prompt}")
    private String systemPrompt;

    /** 最大上下文消息数（从配置文件读取，默认20条） */
    @Value("${ai.max-context-messages:20}")
    private int maxContextMessages;

    /** 基金代码正则模式（6位数字） */
    private static final Pattern FUND_CODE_PATTERN = Pattern.compile("\\d{6}");

    /**
     * 市场相关关键词（来自外部配置 fund.analysis.ai-helper.market-keywords），
     * 用于检测用户是否在询问市场行情，代码不写死具体关键词
     */
    private List<String> marketKeywords() {
        return fundAnalysisProperties.getAiHelper().getMarketKeywords();
    }

    /**
     * 非流式聊天接口
     * <p>
     * 处理流程：保存用户消息 -> 构建消息列表（含系统提示词和历史上下文） -> 调用AI -> 保存AI回复
     *
     * @param userId      用户ID
     * @param userMessage 用户输入的消息内容
     * @param sessionId   会话ID（用于隔离不同对话），null时使用默认会话
     * @return AI 回复的完整文本
     */
    public String chat(Long userId, String userMessage, String sessionId) {
        // 1. 保存用户消息
        saveMessage(userId, sessionId, "user", userMessage);

        // 2. 构建消息列表
        List<ChatMessage> messages = buildMessages(userId, userMessage, sessionId);

        // 3. 调用 AI
        String reply = aiPort.chat(messages);

        // 4. 保存 AI 回复
        saveMessage(userId, sessionId, "assistant", reply);

        return reply;
    }

    /**
     * 流式聊天接口
     * <p>
     * 逐token返回AI回复，适用于前端实现打字机效果的场景。
     * 处理流程与非流式类似，但通过回调函数异步传递结果。
     * 完整回复会在流式结束时保存到数据库。
     *
     * @param userId      用户ID
     * @param userMessage 用户输入的消息内容
     * @param sessionId   会话ID
     * @param onToken     每收到一个token时的回调（参数为token文本）
     * @param onComplete  流式完成时的回调
     * @param onError     发生错误时的回调（参数为异常对象）
     */
    public void chatStream(Long userId, String userMessage, String sessionId,
                           Consumer<String> onToken, Runnable onComplete, Consumer<Throwable> onError) {
        try {
        // 1. 保存用户消息
        saveMessage(userId, sessionId, "user", userMessage);

        // 2. 构建消息列表
        List<ChatMessage> messages = buildMessages(userId, userMessage, sessionId);

        // 3. 收集完整回复用于保存（使用 StringBuffer 保证线程安全）
        StringBuffer fullReply = new StringBuffer();

        // 4. 调用 AI 流式接口
        aiPort.chatStream(messages,
                token -> {
                    fullReply.append(token);
                    onToken.accept(token);
                },
                () -> {
                    // 保存完整回复
                    saveMessage(userId, sessionId, "assistant", fullReply.toString());
                    onComplete.run();
                },
                onError
        );
        } catch (Exception e) {
            log.error("chatStream 调用失败: userId={}", userId, e);
            onError.accept(e);
        }
    }

    /**
     * 获取聊天历史记录
     * <p>
     * 查询指定用户和会话的历史消息，按时间正序返回（最早的消息在前）。
     * 不包含 system 角色的消息。
     *
     * @param userId    用户ID
     * @param sessionId 会话ID
     * @param limit     返回的最大消息条数
     * @return 聊天历史实体列表（按时间正序）
     */
    public List<ChatHistoryEntity> getHistory(Long userId, String sessionId, int limit) {
        QueryWrapper<ChatHistoryEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("user_id", userId)
                .eq("session_id", sessionId)
                .ne("role", "system")
                .orderByDesc("created_at")
                .last("LIMIT " + limit);

        List<ChatHistoryEntity> list = chatHistoryMapper.selectList(wrapper);
        // 反转为时间正序
        java.util.Collections.reverse(list);
        return list;
    }

    /**
     * 清空指定会话的聊天历史
     *
     * @param userId    用户ID
     * @param sessionId 会话ID
     */
    public void clearHistory(Long userId, String sessionId) {
        QueryWrapper<ChatHistoryEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("user_id", userId).eq("session_id", sessionId);
        chatHistoryMapper.delete(wrapper);
    }

    /**
     * 构建完整的AI对话消息列表
     * <p>
     * 消息结构：[system prompt（含基金上下文）] + [历史对话消息] + [当前用户消息]
     * 如果用户消息中提到基金代码，system prompt 会自动补充相关基金的详细数据。
     *
     * @param userId      用户ID
     * @param userMessage 当前用户消息
     * @param sessionId   会话ID
     * @return 构建好的消息列表，可直接传给AI接口
     */
    private List<ChatMessage> buildMessages(Long userId, String userMessage, String sessionId) {
        List<ChatMessage> messages = new ArrayList<>();

        // 1. 检查是否提到基金代码，注入基金数据上下文
        String enrichedSystemPrompt = enrichSystemPrompt(userMessage);

        // 2. 添加 system prompt
        messages.add(new ChatMessage("system", enrichedSystemPrompt));

        // 3. 从数据库加载历史消息作为上下文
        List<ChatHistoryEntity> history = getHistory(userId, sessionId, maxContextMessages);
        for (ChatHistoryEntity h : history) {
            messages.add(new ChatMessage(h.getRole(), h.getContent()));
        }

        // 4. 添加当前用户消息
        messages.add(new ChatMessage("user", userMessage));

        return messages;
    }

    /**
     * 根据用户消息中的基金代码增强系统提示词
     * <p>
     * 使用正则表达式提取用户消息中的6位数字（基金代码），
     * 查询对应的基金信息和最新净值，将数据注入到 system prompt 中。
     * 这样AI在回答时可以参考真实的基金数据，给出更准确的回复。
     *
     * @param userMessage 用户输入的消息
     * @return 增强后的系统提示词（如未提到基金代码则返回原始systemPrompt）
     */
    private String enrichSystemPrompt(String userMessage) {
        Matcher matcher = FUND_CODE_PATTERN.matcher(userMessage);
        List<String> fundCodes = new ArrayList<>();
        while (matcher.find()) {
            fundCodes.add(matcher.group());
        }

        // 检测是否为市场相关问题，注入实时行情数据
        boolean isMarketQuestion = false;
        for (String keyword : marketKeywords()) {
            if (userMessage.contains(keyword)) {
                isMarketQuestion = true;
                break;
            }
        }

        StringBuilder context = new StringBuilder(systemPrompt);

        if (isMarketQuestion) {
            try {
                // 注入大盘指数数据
                var indices = dataSourceAdapter.fetchMarketIndices();
                if (indices != null && !indices.isEmpty()) {
                    context.append("\n\n## 当前大盘指数实时数据\n");
                    for (var index : indices) {
                        String name = index.getOrDefault("name", "");
                        String price = index.getOrDefault("price", "-");
                        String changePct = index.getOrDefault("changePct", "-");
                        String changeAmt = index.getOrDefault("changeAmt", "-");
                        context.append(String.format("- %s: %s点, 涨跌幅: %s%%, 涨跌额: %s\n",
                                name, price, changePct, changeAmt));
                    }
                }

                // 注入板块涨幅数据
                var conceptSectors = dataSourceAdapter.fetchSectorPerformance("concept");
                if (conceptSectors != null && !conceptSectors.isEmpty()) {
                    context.append("\n## 今日涨幅前10的概念板块\n");
                    int count = 0;
                    for (var sector : conceptSectors) {
                        if (count >= 10) break;
                        String name = sector.getOrDefault("name", "");
                        String changePct = sector.getOrDefault("changePct", "-");
                        context.append(String.format("- %s: %s%%\n", name, changePct));
                        count++;
                    }
                }

                var industrySectors = dataSourceAdapter.fetchSectorPerformance("industry");
                if (industrySectors != null && !industrySectors.isEmpty()) {
                    context.append("\n## 今日涨幅前10的行业板块\n");
                    int count = 0;
                    for (var sector : industrySectors) {
                        if (count >= 10) break;
                        String name = sector.getOrDefault("name", "");
                        String changePct = sector.getOrDefault("changePct", "-");
                        context.append(String.format("- %s: %s%%\n", name, changePct));
                        count++;
                    }
                }
            } catch (Exception e) {
                log.warn("获取市场数据注入AI上下文失败: {}", e.getMessage());
            }
        }

        if (fundCodes.isEmpty() && !isMarketQuestion) {
            return systemPrompt;
        }

        if (!fundCodes.isEmpty()) {
            context.append("\n\n## 用户正在询问的基金数据\n");
        } else {
            return context.toString();
        }

        for (String code : fundCodes) {
            FundInfoEntity fund = fundInfoMapper.selectOne(
                    new QueryWrapper<FundInfoEntity>().eq("fund_code", code));
            if (fund != null) {
                context.append(String.format("""
                        ### %s (%s)
                        - 基金名称: %s
                        - 基金类型: %s
                        - 基金子类型: %s
                        - 管理公司: %s
                        - 成立日期: %s
                        - 管理费率: %s%%
                        - 最新规模: %s 亿元
                        """,
                        fund.getFundName(), code,
                        fund.getFundName(),
                        getFundTypeName(fund.getFundType()),
                        fund.getFundSubType() != null ? fund.getFundSubType() : "无",
                        fund.getManageCompany(),
                        fund.getSetupDate(),
                        fund.getManageFeeRate(),
                        fund.getNetAsset()));

                // 查询最新净值
                FundNavEntity latestNav = fundNavMapper.selectOne(
                        new QueryWrapper<FundNavEntity>()
                                .eq("fund_code", code)
                                .eq("is_estimate", 0)
                                .orderByDesc("nav_date")
                                .last("LIMIT 1"));
                if (latestNav != null) {
                    context.append(String.format("- 最新净值: %s (%s)\n",
                            latestNav.getUnitNav(), latestNav.getNavDate()));
                }
            }
        }

        return context.toString();
    }

    /**
     * 保存单条聊天消息到数据库
     *
     * @param userId    用户ID
     * @param sessionId 会话ID（null时使用 "default"）
     * @param role      消息角色（"user" 或 "assistant"）
     * @param content   消息内容
     */
    private void saveMessage(Long userId, String sessionId, String role, String content) {
        ChatHistoryEntity entity = new ChatHistoryEntity();
        entity.setUserId(userId);
        entity.setSessionId(sessionId != null ? sessionId : "default");
        entity.setRole(role);
        entity.setContent(content);
        entity.setTokensUsed(0);
        chatHistoryMapper.insert(entity);
    }

    /**
     * 根据基金类型代码获取中文名称
     */
    private String getFundTypeName(Integer type) {
        if (type == null) return "未知";
        return switch (type) {
            case 1 -> "股票型";
            case 2 -> "混合型";
            case 3 -> "债券型";
            case 4 -> "货币型";
            case 5 -> "另类";
            case 6 -> "FOF";
            case 7 -> "QDII";
            case 0 -> "未分类";
            default -> "未知";
        };
    }
}