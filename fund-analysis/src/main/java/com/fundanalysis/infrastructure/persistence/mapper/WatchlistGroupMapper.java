package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.WatchlistGroupEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 自选分组 Mapper 接口
 * <p>提供对 user_watchlist_group 表的 CRUD 操作，继承 MyBatis-Plus 的 BaseMapper</p>
 */
@Mapper
public interface WatchlistGroupMapper extends BaseMapper<WatchlistGroupEntity> {
}
