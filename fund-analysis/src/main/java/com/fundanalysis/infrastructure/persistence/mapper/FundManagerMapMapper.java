package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.FundManagerMapEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 基金-经理映射数据访问接口
 *
 * <p>提供基金与基金经理映射关系的数据库操作，继承 MyBatis-Plus 的 BaseMapper 获得基础 CRUD 能力。</p>
 *
 * @see FundManagerMapEntity 基金-经理映射实体
 */
@Mapper
public interface FundManagerMapMapper extends BaseMapper<FundManagerMapEntity> {
}
