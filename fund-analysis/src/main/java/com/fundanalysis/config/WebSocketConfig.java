package com.fundanalysis.config;

import com.fundanalysis.api.web.AiWebSocketHandler;
import com.fundanalysis.api.web.DataUpdateWebSocketHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * WebSocket 配置类
 *
 * <p>注册系统中所有的 WebSocket 处理器，配置 WebSocket 端点路径。</p>
 *
 * <p>当前系统提供两个 WebSocket 端点：</p>
 * <ul>
 *   <li>{@code /ws/ai/chat} - AI 聊天 WebSocket，用于实时 AI 对话</li>
 *   <li>{@code /ws/data-update} - 数据更新通知 WebSocket，用于向前端推送数据变更通知</li>
 * </ul>
 *
 * @see AiWebSocketHandler AI 聊天 WebSocket 处理器
 * @see DataUpdateWebSocketHandler 数据更新通知 WebSocket 处理器
 */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketConfigurer {

    /** AI 聊天 WebSocket 处理器 */
    private final AiWebSocketHandler aiWebSocketHandler;

    /** 数据更新通知 WebSocket 处理器 */
    private final DataUpdateWebSocketHandler dataUpdateWebSocketHandler;

    @Value("${cors.allowed-origins:http://localhost:3000}")
    private String allowedOrigins;

    /**
     * 注册 WebSocket 处理器
     *
     * <p>配置 WebSocket 端点路径，并允许所有来源的跨域连接。</p>
     *
     * @param registry WebSocket 处理器注册表
     */
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        String[] origins = allowedOrigins.split(",");

        registry.addHandler(aiWebSocketHandler, "/ws/ai/chat")
                .setAllowedOriginPatterns(origins);

        registry.addHandler(dataUpdateWebSocketHandler, "/ws/data-update")
                .setAllowedOriginPatterns(origins);
    }
}
