package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 自选分组实体
 * <p>对应数据库 user_watchlist_group 表，存储用户的自选基金分组信息，包括分组名称和排序顺序</p>
 */
@Data
@TableName("user_watchlist_group")
public class WatchlistGroupEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String groupName;

    private Integer sortOrder;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
