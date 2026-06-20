package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.UserPortfolioEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户基金组合 Mapper
 */
@Mapper
public interface UserPortfolioMapper extends BaseMapper<UserPortfolioEntity> {
}
