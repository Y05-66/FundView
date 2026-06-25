package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 基金基本信息DTO
 * <p>包含基金代码、名称、类型、费率、规模、净值及定投配置等核心属性</p>
 */
@Data
@Builder
@Schema(description = "基金信息DTO")
public class FundInfoDto {

    @Schema(description = "基金代码")
    private String fundCode;

    @Schema(description = "基金名称")
    private String fundName;

    @Schema(description = "基金类型: 1-股票型 2-混合型 3-债券型 4-货币型 5-另类 6-FOF 7-QDII")
    private Integer fundType;

    @Schema(description = "基金类型名称")
    private String fundTypeName;

    @Schema(description = "基金子类型")
    private String fundSubType;

    @Schema(description = "成立日期")
    private LocalDate setupDate;

    @Schema(description = "基金管理公司")
    private String manageCompany;

    @Schema(description = "托管银行")
    private String custodian;

    @Schema(description = "业绩比较基准")
    private String benchmark;

    @Schema(description = "管理费率")
    private BigDecimal manageFeeRate;

    @Schema(description = "托管费率")
    private BigDecimal custodianFeeRate;

    @Schema(description = "申购费率")
    private BigDecimal purchaseFeeRate;

    @Schema(description = "基金总份额(亿份)")
    private BigDecimal totalShares;

    @Schema(description = "基金净资产(亿元)")
    private BigDecimal netAsset;

    @Schema(description = "状态: 1-正常 2-暂停申购 3-暂停赎回 4-清盘")
    private Integer status;

    @Schema(description = "状态名称")
    private String statusName;

    @Schema(description = "标签列表")
    private List<String> tags;

    @Schema(description = "最新单位净值")
    private BigDecimal unitNav;

    @Schema(description = "当日涨幅(%)")
    private BigDecimal dailyReturn;

    @Schema(description = "近1周收益(%)")
    private BigDecimal return1w;

    @Schema(description = "近1月收益(%)")
    private BigDecimal return1m;

    @Schema(description = "近1年收益(%)")
    private BigDecimal return1y;

    @Schema(description = "是否为实时估值: true-估值 false-实际净值")
    private Boolean isEstimate;

    @Schema(description = "数据日期(非交易日显示上一交易日日期)")
    private LocalDate dataDate;

    @Schema(description = "模拟买入金额(元)")
    private BigDecimal purchaseAmount;

    @Schema(description = "买入时的单位净值")
    private BigDecimal purchaseNav;

    @Schema(description = "模拟买入日期")
    private LocalDate purchaseDate;

    @Schema(description = "定投开关: 0-关闭 1-开启")
    private Integer autoInvestEnabled;

    @Schema(description = "定投金额(元)")
    private BigDecimal autoInvestAmount;

    @Schema(description = "定投频率: daily-每天 mon/tue/wed/thu/fri-每周几")
    private String autoInvestFrequency;

    @Schema(description = "上次定投执行日期")
    private LocalDate autoInvestLastDate;
}
