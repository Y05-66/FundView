package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.SimAccountEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 模拟交易账户 Mapper
 * <p>对应表: sim_account</p>
 * <p>提供模拟账户的 CRUD 操作，继承 MyBatis-Plus BaseMapper</p>
 */
@Mapper
public interface SimAccountMapper extends BaseMapper<SimAccountEntity> {
}
