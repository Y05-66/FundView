package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户实体
 * <p>对应数据库 sys_user 表，存储系统用户信息，包括用户名、手机号、密码哈希、
 * 昵称、头像、风险偏好等级及账号状态等字段</p>
 */
@Data
@TableName("sys_user")
public class UserEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;
    private String phone;
    private String passwordHash;
    private String nickname;
    private String avatarUrl;
    private Integer riskLevel;
    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
