package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.*;
import com.fundanalysis.application.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 用户认证控制器
 *
 * <p>提供用户注册和登录的 REST 接口，是系统认证体系的入口。</p>
 *
 * <p>主要职责：</p>
 * <ul>
 *   <li>用户注册：创建新用户账号并返回 JWT Token</li>
 *   <li>用户登录：验证用户凭据并返回 JWT Token</li>
 * </ul>
 *
 * <p>认证机制：</p>
 * <ul>
 *   <li>密码使用 Spring Security 的 BCrypt 算法加密存储</li>
 *   <li>登录成功后使用 JJWT 库生成 JWT Token</li>
 *   <li>Token 有效期由 jwt.expiration 配置项控制</li>
 *   <li>注册和登录接口不需要认证，属于公开接口</li>
 * </ul>
 *
 * @see UserService 用户业务服务
 */
@Tag(name = "认证", description = "用户认证接口")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    /** 用户业务服务，负责注册、登录等用户相关操作 */
    private final UserService userService;

    /**
     * 用户注册
     *
     * <p>创建新用户账号。注册成功后自动返回 JWT Token，用户无需再次登录。
     * 请求体通过 @Valid 注解触发参数校验，包括：</p>
     * <ul>
     *   <li>用户名：不能为空，长度限制</li>
     *   <li>密码：不能为空，复杂度要求</li>
     *   <li>手机号：格式校验（可选）</li>
     * </ul>
     *
     * @param request 注册请求，包含用户名、密码等注册信息
     * @return 注册成功消息和 JWT Token（包含用户 ID、过期时间等）
     */
    @Operation(summary = "用户注册")
    @PostMapping("/register")
    public ApiResponse<TokenResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ApiResponse.ok("注册成功", userService.register(request));
    }

    /**
     * 用户登录
     *
     * <p>验证用户凭据（用户名和密码），验证通过后返回 JWT Token。
     * 请求体通过 @Valid 注解触发参数校验。</p>
     *
     * @param request 登录请求，包含用户名和密码
     * @return 登录成功消息和 JWT Token
     */
    @Operation(summary = "用户登录")
    @PostMapping("/login")
    public ApiResponse<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return ApiResponse.ok("登录成功", userService.login(request));
    }
}
