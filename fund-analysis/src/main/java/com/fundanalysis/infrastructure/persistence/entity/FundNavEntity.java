package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 基金净值持久化实体类，对应数据库表 fund_nav。
 * <p>
 * 本类是 MyBatis-Plus ORM 实体，与领域层的 {@link com.fundanalysis.domain.model.FundNav}
 * （不可变 record）相对应，通过 {@link com.fundanalysis.infrastructure.persistence.converter.FundEntityConverter}
 * 进行双向转换。
 * </p>
 * <p>
 * 对应数据库表结构：
 * <ul>
 *   <li>id —— 主键，自增</li>
 *   <li>fund_code —— 基金代码，关联 fund_info 表</li>
 *   <li>nav_date —— 净值日期</li>
 *   <li>unit_nav —— 单位净值</li>
 *   <li>cum_nav —— 累计净值</li>
 *   <li>daily_return —— 日涨跌幅（百分比，如 1.23 表示 +1.23%）</li>
 *   <li>acc_return —— 累计收益率</li>
 *   <li>is_estimate —— 是否为估值数据：1=估值（盘中实时估算），0=实际净值（收盘后公布）</li>
 *   <li>created_at —— 记录创建时间（自动填充）</li>
 * </ul>
 * </p>
 * <p>
 * 数据来源与更新规则：
 * <ul>
 *   <li>交易日 9:25-19:00：盘中估值数据（is_estimate=1），由定时任务每分钟更新</li>
 *   <li>交易日 19:00-22:00：尝试获取实际净值（is_estimate=0），每30秒检查一次</li>
 *   <li>非交易日：不抓取新数据，前端显示上一个交易日的实际净值</li>
 *   <li>午夜清理：保留最近40天的净值数据，更早的数据会被清理</li>
 * </ul>
 * </p>
 *
 * @see com.fundanalysis.domain.model.FundNav
 * @see com.fundanalysis.infrastructure.persistence.converter.FundEntityConverter
 */
@Data
@TableName("fund_nav")
public class FundNavEntity {

    /** 主键ID，数据库自增生成 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 基金代码，6位数字，关联 fund_info 表的 fund_code 字段 */
    private String fundCode;

    /** 净值日期，对应交易日 */
    private LocalDate navDate;

    /** 单位净值（Unit NAV），基金每份份额的资产净值 */
    private BigDecimal unitNav;

    /** 累计净值（Cumulative NAV），单位净值 + 历史分红再投资的收益 */
    private BigDecimal cumNav;

    /** 日涨跌幅（百分比），如 1.23 表示当日上涨 1.23%，-0.56 表示下跌 0.56% */
    private BigDecimal dailyReturn;

    /** 累计收益率（百分比），自成立以来的总收益率 */
    private BigDecimal accReturn;

    /**
     * 是否为估值数据标识：
     * <ul>
     *   <li>1 —— 估值数据（盘中实时估算，可能与实际净值有偏差）</li>
     *   <li>0 —— 实际净值（收盘后由基金公司公布的正式净值）</li>
     * </ul>
     */
    private Integer isEstimate;

    /** 记录创建时间，由 MyBatis-Plus 在插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
