package com.fundanalysis.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 基金信息领域模型（不可变记录类）
 *
 * <p>封装基金的基本属性信息，包括基金代码、名称、类型、费率、规模等核心数据。
 * 该类作为领域层的核心模型，与持久化层的 {@code FundInfoEntity} 通过 {@code FundEntityConverter} 进行转换。</p>
 *
 * <p>基金类型编码对照：</p>
 * <ul>
 *   <li>1 - 股票型基金</li>
 *   <li>2 - 混合型基金</li>
 *   <li>3 - 债券型基金</li>
 *   <li>4 - 货币型基金</li>
 *   <li>5 - 另类投资基金</li>
 *   <li>6 - FOF（基金中的基金）</li>
 *   <li>7 - QDII（合格境内机构投资者）</li>
 * </ul>
 *
 * @param id              数据库主键ID
 * @param fundCode        基金代码，如 "000001"，全局唯一标识
 * @param fundName        基金名称，如 "华夏成长混合"
 * @param fundType        基金类型编码，对应 {@link FundType} 枚举的 code 值
 * @param fundSubType     基金子类型，用于更细粒度的分类
 * @param setupDate       基金成立日期
 * @param manageCompany   基金管理公司名称，如 "华夏基金管理有限公司"
 * @param custodian       基金托管人名称，如 "中国建设银行"
 * @param benchmark       业绩比较基准，如 "沪深300指数收益率×80%+中证全债指数收益率×20%"
 * @param manageFeeRate   管理费率（小数形式），如 0.015 表示 1.5%
 * @param custodianFeeRate 托管费率（小数形式），如 0.0025 表示 0.25%
 * @param purchaseFeeRate 申购费率（小数形式），如 0.015 表示 1.5%
 * @param totalShares     基金总份额（单位：亿份）
 * @param netAsset        基金净资产规模（单位：亿元）
 * @param status          基金状态编码，对应 {@link FundStatus} 枚举的 code 值
 * @param tags            基金标签列表，如 ["明星基金", "晨星五星"]，用于前端展示和筛选
 * @param createdAt       记录创建时间
 * @param updatedAt       记录最后更新时间
 */
public record FundInfo(
        Long id,
        String fundCode,
        String fundName,
        Integer fundType,
        String fundSubType,
        LocalDate setupDate,
        String manageCompany,
        String custodian,
        String benchmark,
        BigDecimal manageFeeRate,
        BigDecimal custodianFeeRate,
        BigDecimal purchaseFeeRate,
        BigDecimal totalShares,
        BigDecimal netAsset,
        Integer status,
        List<String> tags,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {}
