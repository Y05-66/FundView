package com.fundanalysis.api.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundanalysis.application.service.AiService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * AI 聊天 WebSocket 处理器
 * 用于微信小程序的流式聊天
 *
 * 协议：
 * 客户端发送: {"type": "chat", "message": "用户消息", "sessionId": "default"}
 * 服务端推送: {"type": "token", "content": "token片段"}
 * 服务端推送: {"type": "done"}
 * 服务端推送: {"type": "error", "content": "错误信息"}
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiWebSocketHandler extends TextWebSocketHandler {

    private final AiService aiService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${jwt.secret}")
    private String jwtSecret;

    /**
     * 有界线程池，用于异步处理 AI 聊天请求
     * <p>核心线程20、最大线程50，等待队列容量200。
     * 超出容量的任务将被拒绝并立即返回错误，防止高并发下任务无限堆积导致 OOM。</p>
     */
    private final ExecutorService chatExecutor = new ThreadPoolExecutor(
            20, 50, 60L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(200),
            // 命名线程工厂
            r -> {
                Thread t = new Thread(r, "ai-chat-worker");
                t.setDaemon(true);
                return t;
            },
            // 拒绝策略：提交失败时返回错误提示，避免批量失败时占用 WebSocket 线程
            new ThreadPoolExecutor.AbortPolicy()
    );

    @jakarta.annotation.PreDestroy
    public void destroy() {
        chatExecutor.shutdown();
        log.info("AiWebSocketHandler chatExecutor 已关闭");
    }

    /** 会话 -> userId 映射，用于识别 WebSocket 连接对应的用户 */
    private final Map<WebSocketSession, Long> sessionUserMap = new ConcurrentHashMap<>();

    /**
     * 会话级锁映射
     * <p>保证同一会话的消息串行发送，避免多个线程同时向同一会话写入消息
     * 导致消息交错或损坏。每个会话对应一个独立的锁对象。</p>
     */
    private final Map<WebSocketSession, Object> sessionLocks = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        // 从 URL 参数中获取 token
        String query = session.getUri() != null ? session.getUri().getQuery() : null;
        Long userId = 0L;

        if (query != null) {
            for (String param : query.split("&")) {
                if (param.startsWith("token=")) {
                    String token = param.substring(6);
                    userId = parseUserId(token);
                    break;
                }
            }
        }

        if (userId == 0L) {
            log.warn("WebSocket 连接拒绝: 未提供有效 token, sessionId={}", session.getId());
            try {
                session.close(CloseStatus.NOT_ACCEPTABLE);
            } catch (IOException e) {
                log.warn("关闭未认证 WebSocket 连接失败", e);
            }
            return;
        }

        sessionUserMap.put(session, userId);
        log.info("WebSocket 连接建立: sessionId={}, userId={}", session.getId(), userId);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            JsonNode root = objectMapper.readTree(message.getPayload());
            String type = root.path("type").asText();

            if ("chat".equals(type)) {
                String userMessage = root.path("message").asText();
                String sessionId = root.path("sessionId").asText("default");
                Long userId = sessionUserMap.getOrDefault(session, 0L);

                handleChatMessage(session, userId, userMessage, sessionId);
            } else if ("ping".equals(type)) {
                sendMessage(session, Map.of("type", "pong"));
            }
        } catch (Exception e) {
            log.error("处理 WebSocket 消息失败", e);
            sendError(session, "消息解析失败");
        }
    }

    /**
     * 处理聊天消息
     *
     * <p>使用有界线程池异步处理 AI 聊天请求，避免阻塞 WebSocket 线程。
     * 通过会话级锁保证消息顺序，通过回调函数实时推送 token 给客户端。</p>
     *
     * @param session   WebSocket 会话
     * @param userId    用户 ID
     * @param message   用户消息内容
     * @param sessionId 会话 ID
     */
    private void handleChatMessage(WebSocketSession session, Long userId, String message, String sessionId) {
        // 使用有界线程池异步处理，不阻塞 WebSocket 线程
        try {
            chatExecutor.submit(() -> {
                try {
                    aiService.chatStream(userId, message, sessionId,
                            // onToken
                            token -> {
                                try {
                                    sendMessage(session, Map.of("type", "token", "content", token));
                                } catch (Exception e) {
                                    log.warn("WebSocket 发送 token 失败", e);
                                }
                            },
                            // onComplete
                            () -> {
                                try {
                                    sendMessage(session, Map.of("type", "done"));
                                } catch (Exception e) {
                                    log.warn("WebSocket 发送 done 失败", e);
                                }
                            },
                            // onError
                            error -> {
                                log.error("AI 流式处理失败", error);
                                sendError(session, "AI 服务暂时不可用，请稍后再试");
                            }
                    );
                } catch (Exception e) {
                    log.error("AI 聊天处理异常", e);
                    sendError(session, "处理消息时出错");
                }
            });
        } catch (RejectedExecutionException e) {
            // 线程池已满：明确拒绝，避免请求无限排队
            log.warn("AI 聊天请求被拒绝（线程池繁忙）: sessionId={}", session.getId());
            sendError(session, "请求过于频繁，请稍后再试");
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessionUserMap.remove(session);
        sessionLocks.remove(session);
        log.info("WebSocket 连接关闭: sessionId={}", session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.error("WebSocket 传输错误: sessionId={}", session.getId(), exception);
        sessionUserMap.remove(session);
    }

    /**
     * 发送消息到 WebSocket 客户端
     *
     * <p>使用会话级锁保证同一会话的消息串行发送，避免多个线程同时写入
     * 导致消息交错或损坏。这是 Spring WebSocket 的已知限制，
     * WebSocketSession.sendMessage() 不是线程安全的。</p>
     *
     * @param session WebSocket 会话
     * @param data    要发送的数据 Map
     */
    private void sendMessage(WebSocketSession session, Map<String, String> data) {
        // 使用会话级锁保证同一会话的消息串行发送，避免消息交错
        Object lock = sessionLocks.computeIfAbsent(session, k -> new Object());
        synchronized (lock) {
            try {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(objectMapper.writeValueAsString(data)));
                }
            } catch (IOException e) {
                log.warn("WebSocket 发送消息失败", e);
            }
        }
    }

    private void sendError(WebSocketSession session, String errorMsg) {
        try {
            sendMessage(session, Map.of("type", "error", "content", errorMsg));
        } catch (Exception e) {
            log.warn("WebSocket 发送错误消息失败", e);
        }
    }

    private Long parseUserId(String token) {
        try {
            SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            String subject = claims.getSubject();
            return subject != null ? Long.parseLong(subject) : 0L;
        } catch (Exception e) {
            log.warn("JWT 解析失败: {}", e.getMessage());
            return 0L;
        }
    }
}