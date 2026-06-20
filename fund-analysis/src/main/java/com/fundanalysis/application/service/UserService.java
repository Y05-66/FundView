package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.api.dto.*;
import com.fundanalysis.api.web.BusinessException;
import com.fundanalysis.infrastructure.persistence.entity.UserEntity;
import com.fundanalysis.infrastructure.persistence.mapper.UserMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * 用户服务
 * <p>
 * 负责用户账户相关的业务逻辑，包括用户注册、登录认证和个人信息管理。
 * 主要职责包括：
 * <ul>
 *   <li>用户注册：校验用户名和手机号唯一性，BCrypt加密密码存储</li>
 *   <li>用户登录：验证用户名密码，生成JWT令牌</li>
 *   <li>个人信息查询与修改：昵称、头像、风险偏好等级等</li>
 * </ul>
 * <p>
 * 认证方案：使用 JJWT 库生成 JWT 令牌，令牌中包含用户ID和用户名，
 * 过期时间从配置文件读取（默认24小时）。密码使用 BCrypt 算法加密存储。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    /** JWT 密钥（从配置文件读取） */
    @Value("${jwt.secret}")
    private String jwtSecret;

    /** JWT 过期时间（毫秒，默认86400000即24小时） */
    @Value("${jwt.expiration:86400000}")
    private long jwtExpiration;

    /** 用户 Mapper */
    private final UserMapper userMapper;
    /** BCrypt 密码编码器 */
    private BCryptPasswordEncoder passwordEncoder;
    /** JWT 签名密钥 */
    private SecretKey signingKey;

    /**
     * 初始化方法（Bean创建后执行）
     * <p>
     * 初始化 BCrypt 密码编码器和 JWT HMAC 签名密钥。
     * 签名密钥从配置的 jwt.secret 字符串派生。
     */
    @PostConstruct
    public void init() {
        this.passwordEncoder = new BCryptPasswordEncoder();
        this.signingKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 用户注册（事务方法）
     * <p>
     * 注册流程：
     * 1. 检查用户名是否已存在
     * 2. 检查手机号是否已注册
     * 3. 创建用户记录（密码BCrypt加密，默认昵称为用户名，默认状态为正常）
     * 4. 生成JWT令牌并返回
     *
     * @param request 注册请求（包含用户名、密码、手机号）
     * @return 令牌响应（包含JWT令牌和用户信息）
     * @throws BusinessException 用户名或手机号已存在时抛出
     */
    @Transactional
    public TokenResponse register(RegisterRequest request) {
        // Check if username exists
        UserEntity existing = userMapper.selectOne(
                new QueryWrapper<UserEntity>().eq("username", request.getUsername()));
        if (existing != null) {
            throw new BusinessException("用户名已存在");
        }

        // Check if phone exists (only if phone is provided)
        if (request.getPhone() != null && !request.getPhone().isEmpty()) {
            existing = userMapper.selectOne(
                    new QueryWrapper<UserEntity>().eq("phone", request.getPhone()));
            if (existing != null) {
                throw new BusinessException("手机号已注册");
            }
        }

        // Create user
        UserEntity user = new UserEntity();
        user.setUsername(request.getUsername());
        user.setPhone(request.getPhone());
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setNickname(request.getUsername());
        user.setStatus(1);
        userMapper.insert(user);

        return generateToken(user);
    }

    /**
     * 用户登录
     * <p>
     * 登录流程：
     * 1. 根据用户名查找用户
     * 2. 验证密码是否匹配
     * 3. 检查账号状态是否正常（status=1）
     * 4. 生成JWT令牌并返回
     *
     * @param request 登录请求（包含用户名和密码）
     * @return 令牌响应（包含JWT令牌和用户信息）
     * @throws BusinessException 用户名/密码错误或账号被禁用时抛出
     */
    public TokenResponse login(LoginRequest request) {
        UserEntity user = userMapper.selectOne(
                new QueryWrapper<UserEntity>().eq("username", request.getUsername()));
        if (user == null) {
            throw new BusinessException("用户名或密码错误");
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BusinessException("用户名或密码错误");
        }

        if (user.getStatus() != 1) {
            throw new BusinessException("账号已被禁用");
        }

        return generateToken(user);
    }

    /**
     * 获取用户个人信息
     * <p>
     * 返回的手机号会进行脱敏处理（中间4位替换为 ****）。
     *
     * @param userId 用户ID
     * @return 用户信息DTO
     * @throws BusinessException 用户不存在时抛出
     */
    public UserInfoDto getUserInfo(Long userId) {
        UserEntity user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        return toUserInfoDto(user);
    }

    /**
     * 更新用户个人资料（事务方法）
     * <p>
     * 仅更新非null的字段（部分更新语义）。
     *
     * @param userId     用户ID
     * @param nickname   新昵称（null表示不更新）
     * @param riskLevel  新风险偏好等级（null表示不更新）
     * @throws BusinessException 用户不存在时抛出
     */
    @Transactional
    public void updateProfile(Long userId, String nickname, Integer riskLevel) {
        UserEntity user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        if (nickname != null) {
            user.setNickname(nickname);
        }
        if (riskLevel != null) {
            user.setRiskLevel(riskLevel);
        }
        userMapper.updateById(user);
    }

    /**
     * 更新用户头像（事务方法）
     *
     * @param userId    用户ID
     * @param avatarUrl 新头像URL地址
     * @throws BusinessException 用户不存在时抛出
     */
    @Transactional
    public void updateAvatar(Long userId, String avatarUrl) {
        UserEntity user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        user.setAvatarUrl(avatarUrl);
        userMapper.updateById(user);
    }

    /**
     * 生成JWT令牌并构建令牌响应（内部方法）
     * <p>
     * JWT令牌包含的声明：
     * - subject: 用户ID
     * - username: 用户名
     * - iat: 签发时间
     * - exp: 过期时间
     *
     * @param user 用户实体
     * @return 令牌响应（包含accessToken、tokenType、expiresIn和用户信息）
     */
    private TokenResponse generateToken(UserEntity user) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + jwtExpiration);

        String token = Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim("username", user.getUsername())
                .issuedAt(now)
                .expiration(expiry)
                .signWith(signingKey)
                .compact();

        return TokenResponse.builder()
                .accessToken(token)
                .tokenType("Bearer")
                .expiresIn(jwtExpiration / 1000)
                .user(toUserInfoDto(user))
                .build();
    }

    /**
     * 将用户实体转换为DTO（内部方法）
     * <p>
     * 手机号脱敏规则：保留前3位和后4位，中间用 **** 替代。
     * 例如：13812345678 -> 138****5678
     *
     * @param user 用户实体
     * @return 用户信息DTO
     */
    private UserInfoDto toUserInfoDto(UserEntity user) {
        String phone = user.getPhone();
        if (phone != null && phone.length() == 11) {
            phone = phone.substring(0, 3) + "****" + phone.substring(7);
        }
        return UserInfoDto.builder()
                .id(user.getId())
                .username(user.getUsername())
                .phone(phone)
                .nickname(user.getNickname())
                .avatarUrl(user.getAvatarUrl())
                .riskLevel(user.getRiskLevel())
                .build();
    }
}
