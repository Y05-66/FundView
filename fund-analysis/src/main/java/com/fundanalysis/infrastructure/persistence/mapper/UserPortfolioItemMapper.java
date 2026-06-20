package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.UserPortfolioItemEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 组合持仓明细 Mapper
 */
@Mapper
public interface UserPortfolioItemMapper extends BaseMapper<UserPortfolioItemEntity> {
}
