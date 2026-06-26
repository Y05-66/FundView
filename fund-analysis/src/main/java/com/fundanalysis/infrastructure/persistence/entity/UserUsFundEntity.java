package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * 用户自选美股基金实体
 */
@Data
@TableName("user_us_fund")
public class UserUsFundEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String fundCode;
    private String fundName;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
