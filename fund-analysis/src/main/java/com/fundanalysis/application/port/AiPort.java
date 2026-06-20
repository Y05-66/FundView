package com.fundanalysis.application.port;

import com.fundanalysis.domain.model.ChatMessage;

import java.util.List;
import java.util.function.Consumer;

/**
 * AI 服务端口接口（六边形架构 - 出站端口）
 */
public interface AiPort {

    /**
     * 非流式聊天，返回完整回复
     */
    String chat(List<ChatMessage> messages);

    /**
     * 流式聊天，逐 token 回调
     *
     * @param messages   消息列表
     * @param onToken    每收到一个 token 片段时回调
     * @param onComplete 流结束时回调
     * @param onError    出错时回调
     */
    void chatStream(List<ChatMessage> messages, Consumer<String> onToken, Runnable onComplete, Consumer<Throwable> onError);
}
