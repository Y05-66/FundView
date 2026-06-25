package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.SimTradeEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 模拟交易记录 Mapper
 * <p>对应表: sim_trade</p>
 * <p>记录每笔模拟买入/卖出交易的详细信息</p>
 */
@Mapper
public interface SimTradeMapper extends BaseMapper<SimTradeEntity> {
}
