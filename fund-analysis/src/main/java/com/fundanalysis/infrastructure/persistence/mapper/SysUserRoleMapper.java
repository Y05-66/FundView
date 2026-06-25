package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.SysUserRoleEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 用户-角色映射 Mapper
 */
@Mapper
public interface SysUserRoleMapper extends BaseMapper<SysUserRoleEntity> {

    /**
     * 检查用户是否拥有指定角色
     *
     * @param userId   用户ID
     * @param roleCode 角色编码（如 ADMIN）
     * @return 拥有该角色返回 true
     */
    @Select("SELECT COUNT(*) FROM sys_user_role sur " +
            "INNER JOIN sys_role sr ON sur.role_id = sr.id " +
            "WHERE sur.user_id = #{userId} AND sr.role_code = #{roleCode}")
    boolean hasRole(Long userId, String roleCode);
}
