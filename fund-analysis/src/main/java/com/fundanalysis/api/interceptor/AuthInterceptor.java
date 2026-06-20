package com.fundanalysis.api.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundanalysis.api.dto.ApiResponse;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

/**
 * JWT 认证拦截器
 * <p>
 * 基金分析系统采用 Spring MVC 拦截器（而非 Spring Security 过滤器链）实现用户认证。
 * 该拦截器在请求到达 Controller 之前进行 JWT 令牌校验，通过后将用户信息
 * （userId、username）设置到请求属性中，供后续业务逻辑使用。
 * </p>
 * <p>
 * 工作流程：
 * <ol>
 *   <li>从请求头中提取 Authorization 字段</li>
 *   <li>验证 Bearer 前缀并提取 JWT 令牌</li>
 *   <li>使用 HMAC-SHA 密钥解析并验证令牌签名和有效期</li>
 *   <li>将令牌中的 userId 和 username 存入请求属性</li>
 *   <li>验证失败时返回 401 错误响应</li>
 * </ol>
 * </p>
 * <p>
 * 注意：并非所有接口都需要认证。在 {@link com.fundanalysis.config.WebMvcConfig} 中
 * 配置了需要拦截的路径模式，公开接口（如 /funds/**、/analysis/** 等）不会经过此拦截器。
 * </p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    /** JWT 签名密钥，从 application.yml 的 jwt.secret 配置项读取 */
    @Value("${jwt.secret}")
    private String jwtSecret;

    /** 请求头名称，默认为 "Authorization" */
    @Value("${jwt.header:Authorization}")
    private String header;

    /** Bearer 令牌前缀，默认为 "Bearer "（注意末尾有空格） */
    @Value("${jwt.prefix:Bearer }")
    private String prefix;

    /** JSON 序列化工具，用于将错误响应转换为 JSON 字符串写入响应体 */
    private final ObjectMapper objectMapper;

    /** HMAC-SHA 签名密钥对象，在 init() 方法中根据 jwtSecret 字符串生成 */
    private SecretKey signingKey;

    /**
     * 初始化签名密钥
     * <p>
     * 在 Bean 初始化完成后，将配置文件中的密钥字符串转换为 HMAC-SHA 密钥对象。
     * 使用 {@code @PostConstruct} 确保在依赖注入完成后再执行初始化。
     * </p>
     */
    @PostConstruct
    public void init() {
        // 将密钥字符串转换为 HMAC-SHA 密钥，用于后续的 JWT 签名验证
        this.signingKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 请求预处理方法，在 Controller 方法执行之前调用
     * <p>
     * 执行 JWT 认证的核心逻辑：
     * 1. 放行 CORS 预检请求（OPTIONS 方法）
     * 2. 提取并验证 JWT 令牌
     * 3. 解析令牌中的用户信息并存入请求属性
     * </p>
     *
     * @param request  HTTP 请求对象
     * @param response HTTP 响应对象
     * @param handler  请求处理器（通常是 Controller 方法）
     * @return true 表示认证通过，请求继续处理；false 表示认证失败，已写入错误响应
     * @throws Exception 处理过程中可能抛出的异常
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // CORS 预检请求（OPTIONS）直接放行，无需认证
        // 浏览器在跨域请求前会先发送 OPTIONS 请求确认服务端是否允许跨域
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        // 从请求头中获取认证信息
        String authHeader = request.getHeader(header);
        // 检查认证头是否存在且以正确的前缀（"Bearer "）开头
        if (authHeader == null || !authHeader.startsWith(prefix)) {
            writeError(response, 401, "未提供认证令牌");
            return false;
        }

        // 去除前缀，提取纯 JWT 令牌字符串
        String token = authHeader.substring(prefix.length());
        try {
            // 使用 JJWT 库解析并验证 JWT 令牌
            // 验证内容包括：签名有效性、令牌是否过期等
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)     // 设置签名验证密钥
                    .build()
                    .parseSignedClaims(token)   // 解析并验证签名
                    .getPayload();              // 获取令牌载荷（Claims）

            // 将令牌中的用户信息存入请求属性，供 Controller 或 Service 使用
            // claims.getSubject() 存储的是用户 ID
            request.setAttribute("userId", claims.getSubject());
            // 自定义 claim "username" 存储的是用户名
            request.setAttribute("username", claims.get("username", String.class));
            return true;
        } catch (Exception e) {
            // 令牌解析失败，可能原因：签名不匹配、令牌已过期、格式错误等
            log.warn("Invalid JWT token: {}", e.getMessage());
            writeError(response, 401, "认证令牌无效或已过期");
            return false;
        }
    }

    /**
     * 向响应中写入 JSON 格式的错误信息
     * <p>
     * 统一使用 {@link ApiResponse} 格式输出错误，确保前端能以一致的方式解析所有错误响应。
     * </p>
     *
     * @param response HTTP 响应对象
     * @param code     HTTP 状态码（如 401）
     * @param message  错误描述信息
     * @throws Exception 写入响应时可能抛出的 IO 异常
     */
    private void writeError(HttpServletResponse response, int code, String message) throws Exception {
        // 设置 HTTP 状态码
        response.setStatus(code);
        // 设置响应内容类型为 JSON，确保中文等字符正确编码
        response.setContentType("application/json;charset=UTF-8");
        // 使用 ApiResponse 统一错误格式
        ApiResponse<Void> apiResponse = ApiResponse.error(code, message);
        // 将错误响应序列化为 JSON 并写入响应输出流
        response.getWriter().write(objectMapper.writeValueAsString(apiResponse));
    }
}
