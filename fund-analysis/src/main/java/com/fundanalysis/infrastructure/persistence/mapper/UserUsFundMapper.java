package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.UserUsFundEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户自选美股基金 Mapper
 * <p>提供 user_us_fund 表的基础 CRUD 操作，继承 MyBatis-Plus 的 BaseMapper。</p>
 *
 * @see UserUsFundEntity
 */
@Mapper
public interface UserUsFundMapper extends BaseMapper<UserUsFundEntity> {
}
