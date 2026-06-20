package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.FundManagerEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 基金经理 Mapper 接口
 * <p>提供对 fund_manager 表的 CRUD 操作，继承 MyBatis-Plus 的 BaseMapper</p>
 */
@Mapper
public interface FundManagerMapper extends BaseMapper<FundManagerEntity> {
}
