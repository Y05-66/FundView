package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.UserAlertLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户提醒触发日志数据访问接口
 *
 * <p>提供提醒触发日志的数据库操作，继承 MyBatis-Plus 的 BaseMapper 获得基础 CRUD 能力。</p>
 *
 * @see UserAlertLogEntity 提醒日志实体
 */
@Mapper
public interface UserAlertLogMapper extends BaseMapper<UserAlertLogEntity> {
}
