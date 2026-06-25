package com.fundanalysis.domain.model;

import java.util.List;

/**
 * AI 聊天消息域模型
 *
 * @param role    角色：system, user, assistant
 * @param content 文本内容（纯文本消息使用）
 * @param parts   多模态内容部分（图片+文本消息使用，优先级高于 content）
 */
public record ChatMessage(
    String role,
    String content,
    List<ContentPart> parts
) {
    /** 纯文本消息构造器 */
    public ChatMessage(String role, String content) {
        this(role, content, null);
    }

    /** 多模态消息构造器 */
    public static ChatMessage withImage(String role, String text, String imageUrl) {
        return new ChatMessage(role, text, List.of(
            new ContentPart("text", text, null),
            new ContentPart("image_url", null, imageUrl)
        ));
    }

    /** 判断是否为多模态消息 */
    public boolean isMultimodal() {
        return parts != null && !parts.isEmpty();
    }

    /**
     * 内容部分（支持文本和图片）
     *
     * @param type     类型：text 或 image_url
     * @param text     文本内容（type=text 时使用）
     * @param imageUrl 图片URL（type=image_url 时使用，支持 base64 和 http URL）
     */
    public record ContentPart(
        String type,
        String text,
        String imageUrl
    ) {}
}
