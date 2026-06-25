package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.api.dto.UserInfoDto;
import com.fundanalysis.application.service.FileStorageService;
import com.fundanalysis.application.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * 用户信息管理控制器
 *
 * <p>提供用户个人信息管理的 REST 接口，需要 JWT 认证才能访问。</p>
 *
 * <p>主要职责：</p>
 * <ul>
 *   <li>获取用户个人信息（昵称、头像、风险偏好等）</li>
 *   <li>更新用户个人信息（昵称、风险等级等）</li>
 *   <li>上传用户头像图片</li>
 * </ul>
 *
 * <p>认证说明：所有接口均需要有效的 JWT Token。用户 ID 从请求属性中获取，
 * 由上游的 {@link com.fundanalysis.api.interceptor.AuthInterceptor} 解析 Token 后设置。</p>
 *
 * @see UserService 用户业务服务
 * @see FileStorageService 文件存储服务
 */
@Tag(name = "用户", description = "用户信息管理接口")
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    /** 用户业务服务，负责用户信息的查询和更新 */
    private final UserService userService;

    /** 文件存储服务，负责头像等文件的存储 */
    private final FileStorageService fileStorageService;

    /**
     * 获取当前登录用户的个人信息
     *
     * <p>从请求属性中获取经过认证的用户 ID，查询并返回用户的详细信息，
     * 包括昵称、头像 URL、风险偏好等级等。</p>
     *
     * @param request HTTP 请求对象，其中包含由拦截器设置的 userId 属性
     * @return 用户信息 DTO
     */
    @Operation(summary = "获取用户信息")
    @GetMapping("/profile")
    public ApiResponse<UserInfoDto> getProfile(HttpServletRequest request) {
        // 从请求属性中获取由 AuthInterceptor 解析并设置的用户 ID
        Object userIdAttr = request.getAttribute("userId");
        if (userIdAttr == null) {
            return ApiResponse.error(401, "未登录");
        }
        Long userId = Long.valueOf(userIdAttr.toString());
        return ApiResponse.ok(userService.getUserInfo(userId));
    }

    /**
     * 更新当前登录用户的个人信息
     *
     * <p>支持部分更新，只更新传入的非空字段。可更新的字段包括：</p>
     * <ul>
     *   <li>nickname：用户昵称</li>
     *   <li>riskLevel：风险偏好等级（如 1=保守型, 2=稳健型, 3=平衡型, 4=成长型, 5=进取型）</li>
     * </ul>
     *
     * @param request   HTTP 请求对象，其中包含由拦截器设置的 userId 属性
     * @param nickname  新的用户昵称（可选，null 表示不更新）
     * @param riskLevel 新的风险偏好等级（可选，null 表示不更新）
     * @return 操作结果
     */
    @Operation(summary = "更新用户信息")
    @PutMapping("/profile")
    public ApiResponse<Void> updateProfile(
            HttpServletRequest request,
            @RequestParam(required = false) String nickname,
            @RequestParam(required = false) Integer riskLevel) {
        Object userIdAttr2 = request.getAttribute("userId");
        if (userIdAttr2 == null) {
            return ApiResponse.error(401, "未登录");
        }
        Long userId2 = Long.valueOf(userIdAttr2.toString());
        userService.updateProfile(userId2, nickname, riskLevel);
        return ApiResponse.ok(null);
    }

    /**
     * 上传用户头像
     *
     * <p>接收用户上传的头像图片文件，存储到服务器并自动更新用户的头像 URL。
     * 文件通过 {@link FileStorageService} 存储到 "avatars" 目录下。</p>
     *
     * <p>上传成功后会自动调用 {@link UserService#updateAvatar} 更新用户头像字段，
     * 无需前端额外调用更新接口。</p>
     *
     * @param request HTTP 请求对象，其中包含由拦截器设置的 userId 属性
     * @param file    上传的头像图片文件
     * @return 包含头像访问 URL 的 Map（key 为 "avatarUrl"）
     */
    @Operation(summary = "上传头像")
    @PostMapping("/avatar/upload")
    public ApiResponse<Map<String, String>> uploadAvatar(
            HttpServletRequest request,
            @RequestParam("file") MultipartFile file) {
        Object userIdAttr3 = request.getAttribute("userId");
        if (userIdAttr3 == null) {
            return ApiResponse.error(401, "未登录");
        }
        Long userId3 = Long.valueOf(userIdAttr3.toString());
        // 将文件存储到 "avatars" 目录，返回可访问的 URL
        String url = fileStorageService.store(file, "avatars");
        // 上传成功后自动更新用户头像
        userService.updateAvatar(userId3, url);
        return ApiResponse.ok(Map.of("avatarUrl", url));
    }
}
