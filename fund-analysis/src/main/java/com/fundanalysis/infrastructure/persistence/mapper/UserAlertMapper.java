package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.UserAlertEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户基金提醒数据访问接口
 *
 * <p>提供用户提醒规则的数据库操作，继承 MyBatis-Plus 的 BaseMapper 获得基础 CRUD 能力。</p>
 *
 * @see UserAlertEntity 用户提醒实体
 */
@Mapper
public interface UserAlertMapper extends BaseMapper<UserAlertEntity> {
}
