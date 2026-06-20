package com.fundanalysis.api.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 聊天请求 DTO
 * <p>
 * 对应前端发起的 AI 聊天/智能问答请求的请求体。
 * 采用 Java record 定义，天然不可变。compact 构造器中对 {@code sessionId} 进行了空值处理，
 * 若客户端未传入会话 ID，则默认使用 "default" 作为会话标识。
 * </p>
 * <p>
 * 请求体示例：
 * <pre>
 * {
 *   "message": "帮我分析一下易方达蓝筹精选基金",
 *   "sessionId": "user-session-001"
 * }
 * </pre>
 * </p>
 *
 * @param message   用户发送的消息内容，不能为空（通过 {@link NotBlank} 校验）
 * @param sessionId 会话 ID，用于区分不同的对话上下文，为空时默认为 "default"
 */
public record ChatRequest(
        /** 消息内容，使用 @NotBlank 注解确保不能为空白字符串 */
        @NotBlank(message = "消息内容不能为空")
        String message,

        /** 会话标识符，用于维护多轮对话的上下文 */
        String sessionId
) {
    /**
     * 紧凑构造器（Compact Constructor）
     * <p>
     * Java record 的紧凑构造器在对象实例化时执行参数校验和默认值设置。
     * 这里将 sessionId 为空或空白的情况统一替换为 "default"，
     * 确保后续业务逻辑始终能获取到有效的会话标识。
     * </p>
     */
    public ChatRequest {
        // 若客户端未传入 sessionId 或传入空白字符串，则使用默认会话标识
        if (sessionId == null || sessionId.isBlank()) {
            sessionId = "default";
        }
    }
}
