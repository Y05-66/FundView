package com.fundanalysis.api.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 数据更新WebSocket处理器
 *
 * <p>当后端数据发生变化时，向前端推送更新通知，实现页面自动刷新。</p>
 */
@Slf4j
@Component
public class DataUpdateWebSocketHandler extends TextWebSocketHandler {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${jwt.secret}")
    private String jwtSecret;

    /**
     * WebSocket 会话集合
     * <p>使用 CopyOnWriteArraySet 保证迭代安全，适合读多写少的场景。
     * 会话连接时添加，断开时移除。</p>
     */
    private final Set<WebSocketSession> sessions = new CopyOnWriteArraySet<>();

    /**
     * 会话级锁映射
     * <p>保证同一会话的消息串行发送，避免多个线程同时向同一会话写入消息
     * 导致消息交错或损坏。当 notifyUpdate 被多个调度器并发调用时，
     * 通过会话级锁确保每个会话的消息顺序正确。</p>
     */
    private final Map<WebSocketSession, Object> sessionLocks = new ConcurrentHashMap<>();

    /**
     * WebSocket连接建立后的回调
     *
     * <p>从URL查询参数中解析JWT token进行身份验证。
     * 如果token缺失或无效，关闭连接。</p>
     *
     * @param session WebSocket会话对象
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        // JWT 验证：从 query param 中获取 token
        String query = session.getUri() != null ? session.getUri().getQuery() : null;
        if (query != null) {
            for (String param : query.split("&")) {
                if (param.startsWith("token=")) {
                    String token = param.substring(6);
                    Long userId = parseUserId(token);
                    if (userId != null && userId > 0) {
                        sessions.add(session);
                        log.info("DataUpdate WebSocket connected: sessionId={}, userId={}", session.getId(), userId);
                        return;
                    }
                }
            }
        }
        // No valid token — reject the connection
        log.warn("DataUpdate WebSocket 连接被拒绝：缺少有效的JWT token, sessionId={}", session.getId());
        try {
            session.close(org.springframework.web.socket.CloseStatus.NOT_ACCEPTABLE);
        } catch (IOException e) {
            log.warn("关闭未认证WebSocket连接失败: {}", e.getMessage());
        }
    }

    /**
     * WebSocket连接关闭后的回调
     *
     * <p>从会话集合中移除已断开的会话，避免向无效会话发送消息。</p>
     *
     * @param session WebSocket会话对象
     * @param status  关闭状态码
     */
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
        sessionLocks.remove(session);
        log.info("DataUpdate WebSocket disconnected: {}", session.getId());
    }

    /**
     * 处理客户端发送的文本消息
     *
     * <p>客户端可以发送消息订阅特定数据类型，当前仅记录日志。</p>
     *
     * @param session WebSocket会话对象
     * @param message 客户端发送的文本消息
     */
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // 客户端可以发送消息订阅特定数据类型
        log.debug("Received message from {}: {}", session.getId(), message.getPayload());
    }

    /**
     * 向所有连接的客户端推送数据更新通知
     *
     * @param updateType 更新类型: "fund_list", "sector", "market_index", "fund_detail"
     * @param data 更新数据
     */
    public void notifyUpdate(String updateType, Object data) {
        if (sessions.isEmpty()) {
            return;
        }

        Map<String, Object> notification = Map.of(
                "type", "data_update",
                "updateType", updateType,
                "data", data,
                "timestamp", System.currentTimeMillis()
        );

        try {
            String json = objectMapper.writeValueAsString(notification);
            TextMessage message = new TextMessage(json);

            // 遍历所有连接的会话，发送更新通知
            for (WebSocketSession session : sessions) {
                if (session.isOpen()) {
                    // 使用会话级锁保证同一会话的消息串行发送
                    // 当多个调度器并发调用 notifyUpdate 时，避免消息交错
                    Object lock = sessionLocks.computeIfAbsent(session, k -> new Object());
                    synchronized (lock) {
                        try {
                            session.sendMessage(message);
                        } catch (IOException e) {
                            log.warn("Failed to send message to session {}: {}", session.getId(), e.getMessage());
                            sessions.remove(session);
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to serialize notification: {}", e.getMessage());
        }
    }

    /**
     * 通知基金列表更新
     */
    public void notifyFundListUpdate() {
        notifyUpdate("fund_list", Map.of("message", "基金数据已更新"));
    }

    /**
     * 通知板块数据更新
     */
    public void notifySectorUpdate(String sectorType) {
        notifyUpdate("sector", Map.of("sectorType", sectorType, "message", "板块数据已更新"));
    }

    /**
     * 通知市场指数更新
     */
    public void notifyMarketIndexUpdate() {
        notifyUpdate("market_index", Map.of("message", "市场指数已更新"));
    }

    /**
     * 通知基金详情更新
     */
    public void notifyFundDetailUpdate(String fundCode) {
        notifyUpdate("fund_detail", Map.of("fundCode", fundCode, "message", "基金详情已更新"));
    }

    /**
     * 获取当前连接数
     */
    public int getConnectedCount() {
        return sessions.size();
    }

    /**
     * 解析JWT token中的用户ID
     *
     * @param token JWT token字符串
     * @return 用户ID，解析失败返回null
     */
    private Long parseUserId(String token) {
        try {
            SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            String subject = claims.getSubject();
            return subject != null ? Long.parseLong(subject) : null;
        } catch (Exception e) {
            log.warn("JWT 解析失败: {}", e.getMessage());
            return null;
        }
    }
}
