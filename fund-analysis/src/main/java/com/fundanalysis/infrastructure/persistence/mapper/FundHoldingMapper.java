package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.FundHoldingEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 基金持仓 Mapper 接口
 * <p>提供对 fund_holding 表的 CRUD 操作，继承 MyBatis-Plus 的 BaseMapper</p>
 */
@Mapper
public interface FundHoldingMapper extends BaseMapper<FundHoldingEntity> {
}
