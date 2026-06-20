package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 基金信息持久化实体类，对应数据库表 fund_info。
 * <p>
 * 本类是 MyBatis-Plus ORM 实体，与领域层的 {@link com.fundanalysis.domain.model.FundInfo}
 * （不可变 record）相对应，通过 {@link com.fundanalysis.infrastructure.persistence.converter.FundEntityConverter}
 * 进行双向转换。
 * </p>
 * <p>
 * 对应数据库表结构：
 * <ul>
 *   <li>id —— 主键，自增</li>
 *   <li>fund_code —— 基金代码（6位数字），唯一标识</li>
 *   <li>fund_name —— 基金名称</li>
 *   <li>fund_type —— 基金大类（1=股票型, 2=混合型, 3=债券型, 4=货币型, 5=另类, 6=FOF, 7=QDII）</li>
 *   <li>fund_sub_type —— 基金子类型中文名称</li>
 *   <li>setup_date —— 基金成立日期</li>
 *   <li>manage_company —— 基金管理公司</li>
 *   <li>custodian —— 基金托管人</li>
 *   <li>benchmark —— 业绩比较基准</li>
 *   <li>manage_fee_rate —— 管理费率</li>
 *   <li>custodian_fee_rate —— 托管费率</li>
 *   <li>total_shares —— 基金总份额</li>
 *   <li>net_asset —— 基金净资产</li>
 *   <li>status —— 基金状态（1=正常, 0=已清盘等）</li>
 *   <li>tags —— 标签，JSON 数组格式存储</li>
 *   <li>created_at —— 记录创建时间（自动填充）</li>
 *   <li>updated_at —— 记录更新时间（自动填充）</li>
 * </ul>
 * </p>
 *
 * @see com.fundanalysis.domain.model.FundInfo
 * @see com.fundanalysis.infrastructure.persistence.converter.FundEntityConverter
 */
@Data
@TableName("fund_info")
public class FundInfoEntity {

    /** 主键ID，数据库自增生成 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 基金代码，6位数字，如 "000001" */
    private String fundCode;

    /** 基金名称，如 "华夏成长混合" */
    private String fundName;

    /** 基金大类编码：1=股票型, 2=混合型, 3=债券型, 4=货币型, 5=另类, 6=FOF, 7=QDII */
    private Integer fundType;

    /** 基金子类型中文名称，如 "混合型-偏股"、"债券型-长债" */
    private String fundSubType;

    /** 基金成立日期 */
    private LocalDate setupDate;

    /** 基金管理公司名称 */
    private String manageCompany;

    /** 基金托管人名称 */
    private String custodian;

    /** 业绩比较基准，如 "沪深300指数收益率×80%+中证全债指数收益率×20%" */
    private String benchmark;

    /** 管理费率（年化），如 0.015 表示 1.5% */
    private BigDecimal manageFeeRate;

    /** 托管费率（年化），如 0.0025 表示 0.25% */
    private BigDecimal custodianFeeRate;

    /** 申购费率（前端收费），如 0.015 表示 1.5% */
    private BigDecimal purchaseFeeRate;

    /** 基金总份额（亿份） */
    private BigDecimal totalShares;

    /** 基金净资产规模（亿元） */
    private BigDecimal netAsset;

    /** 基金状态：1=正常运作, 0=已清盘或其他非正常状态 */
    private Integer status;

    /** 标签列表，JSON 数组格式存储，如 '["大盘","价值","沪深300"]' */
    private String tags;

    /** 被搜索次数，用于热门基金排序 */
    private Integer searchCount;

    /** 投资区域：US=美股, HK=港股, EU=欧洲, MIXED=混合, NULL=未分类 */
    private String marketRegion;

    /** 记录创建时间，由 MyBatis-Plus 在插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 记录最后更新时间，由 MyBatis-Plus 在插入和更新时自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
