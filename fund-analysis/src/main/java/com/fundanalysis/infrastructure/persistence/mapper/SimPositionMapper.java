package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.SimPositionEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 模拟持仓 Mapper
 * <p>对应表: sim_position</p>
 * <p>记录用户在每只基金上的持仓份额、成本、盈亏等信息</p>
 * <p>每个用户+基金组合唯一 (user_id, fund_code)</p>
 */
@Mapper
public interface SimPositionMapper extends BaseMapper<SimPositionEntity> {
}
