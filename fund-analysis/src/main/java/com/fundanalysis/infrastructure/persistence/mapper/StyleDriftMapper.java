package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.StyleDriftEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 风格漂移检测数据访问接口
 *
 * <p>提供风格漂移检测结果的数据库操作，继承 MyBatis-Plus 的 BaseMapper 获得基础 CRUD 能力。</p>
 *
 * @see StyleDriftEntity 风格漂移检测实体
 */
@Mapper
public interface StyleDriftMapper extends BaseMapper<StyleDriftEntity> {

    /**
     * 按基金代码查询风格漂移历史记录
     *
     * <p>按检测日期降序返回指定基金的风格漂移记录，用于展示漂移趋势。</p>
     *
     * @param fundCode 基金代码
     * @param limit    返回记录数上限
     * @return 风格漂移记录列表，按检测日期降序排列
     */
    @Select("SELECT * FROM style_drift WHERE fund_code = #{fundCode} ORDER BY detect_date DESC LIMIT #{limit}")
    List<StyleDriftEntity> selectByFundCode(@Param("fundCode") String fundCode, @Param("limit") int limit);
}
