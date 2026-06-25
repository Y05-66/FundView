package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.SimAccountSnapshotEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 模拟账户每日快照 Mapper
 * <p>对应表: sim_account_snapshot</p>
 * <p>记录每个交易日的账户总资产、盈亏、收益率等快照数据</p>
 * <p>用于绘制收益曲线和计算最大回撤等指标</p>
 */
@Mapper
public interface SimAccountSnapshotMapper extends BaseMapper<SimAccountSnapshotEntity> {
}
