package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.HealthScoreEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 健康评分 Mapper 接口
 * <p>提供对 health_score 表的 CRUD 操作，继承 MyBatis-Plus 的 BaseMapper</p>
 */
@Mapper
public interface HealthScoreMapper extends BaseMapper<HealthScoreEntity> {
}
