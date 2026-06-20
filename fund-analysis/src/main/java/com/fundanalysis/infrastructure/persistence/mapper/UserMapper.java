package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.UserEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户 Mapper 接口
 * <p>提供对 sys_user 表的 CRUD 操作，继承 MyBatis-Plus 的 BaseMapper</p>
 */
@Mapper
public interface UserMapper extends BaseMapper<UserEntity> {
}
