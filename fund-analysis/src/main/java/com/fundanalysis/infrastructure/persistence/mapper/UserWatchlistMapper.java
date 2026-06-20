package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.UserWatchlistEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户自选 Mapper 接口
 * <p>提供对 user_watchlist 表的 CRUD 操作，继承 MyBatis-Plus 的 BaseMapper</p>
 */
@Mapper
public interface UserWatchlistMapper extends BaseMapper<UserWatchlistEntity> {
}
