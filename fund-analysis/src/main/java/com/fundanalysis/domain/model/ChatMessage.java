package com.fundanalysis.domain.model;

/**
 * AI 聊天消息域模型
 */
public record ChatMessage(
    String role,      // "system", "user", "assistant"
    String content
) {}
