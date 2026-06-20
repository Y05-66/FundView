package com.fundanalysis.infrastructure.persistence.converter;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundanalysis.domain.model.FundHolding;
import com.fundanalysis.domain.model.FundInfo;
import com.fundanalysis.domain.model.FundManager;
import com.fundanalysis.domain.model.FundNav;
import com.fundanalysis.infrastructure.persistence.entity.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * 基金领域模型与持久化实体之间的转换器。
 * <p>
 * 本类遵循六边形架构（端口与适配器模式），负责在领域层（Domain）的不可变 record 类型
 * 和基础设施层（Infrastructure）的 MyBatis-Plus 实体类之间进行双向转换。
 * </p>
 * <p>
 * 转换范围：
 * <ul>
 *   <li>{@link FundInfo} <-> {@link FundInfoEntity} —— 基金基本信息</li>
 *   <li>{@link FundNav} <-> {@link FundNavEntity} —— 基金净值数据</li>
 *   <li>{@link FundHolding} -> 领域模型（单向） —— 基金持仓数据</li>
 *   <li>{@link FundManager} -> 领域模型（单向） —— 基金经理信息</li>
 * </ul>
 * </p>
 * <p>
 * 特殊处理：
 * <ul>
 *   <li>tags 字段在实体中以 JSON 字符串存储，转换时自动序列化/反序列化为 List&lt;String&gt;</li>
 *   <li>所有转换方法都支持 null 输入，输入为 null 时返回 null</li>
 * </ul>
 * </p>
 *
 * @see FundInfo
 * @see FundNav
 * @see FundHolding
 * @see FundManager
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FundEntityConverter {

    /** Jackson JSON 序列化/反序列化器，用于 tags 字段的 JSON 转换 */
    private final ObjectMapper objectMapper;

    /**
     * 将基金信息持久化实体转换为领域模型。
     * <p>
     * 转换过程中将 tags 字段从 JSON 字符串反序列化为字符串列表。
     * </p>
     *
     * @param entity 基金信息持久化实体
     * @return 基金信息领域模型（不可变 record），输入为 null 时返回 null
     */
    public FundInfo toDomain(FundInfoEntity entity) {
        if (entity == null) return null;
        List<String> tags = parseTags(entity.getTags());
        return new FundInfo(
                entity.getId(),
                entity.getFundCode(),
                entity.getFundName(),
                entity.getFundType(),
                entity.getFundSubType(),
                entity.getSetupDate(),
                entity.getManageCompany(),
                entity.getCustodian(),
                entity.getBenchmark(),
                entity.getManageFeeRate(),
                entity.getCustodianFeeRate(),
                entity.getPurchaseFeeRate(),
                entity.getTotalShares(),
                entity.getNetAsset(),
                entity.getStatus(),
                tags,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    /**
     * 将基金信息领域模型转换为持久化实体。
     * <p>
     * 转换过程中将 tags 字段从字符串列表序列化为 JSON 字符串。
     * </p>
     *
     * @param domain 基金信息领域模型
     * @return 基金信息持久化实体，输入为 null 时返回 null
     */
    public FundInfoEntity toEntity(FundInfo domain) {
        if (domain == null) return null;
        FundInfoEntity entity = new FundInfoEntity();
        entity.setId(domain.id());
        entity.setFundCode(domain.fundCode());
        entity.setFundName(domain.fundName());
        entity.setFundType(domain.fundType());
        entity.setFundSubType(domain.fundSubType());
        entity.setSetupDate(domain.setupDate());
        entity.setManageCompany(domain.manageCompany());
        entity.setCustodian(domain.custodian());
        entity.setBenchmark(domain.benchmark());
        entity.setManageFeeRate(domain.manageFeeRate());
        entity.setCustodianFeeRate(domain.custodianFeeRate());
        entity.setPurchaseFeeRate(domain.purchaseFeeRate());
        entity.setTotalShares(domain.totalShares());
        entity.setNetAsset(domain.netAsset());
        entity.setStatus(domain.status());
        entity.setTags(writeTags(domain.tags()));
        return entity;
    }

    /**
     * 将基金净值持久化实体转换为领域模型。
     *
     * @param entity 基金净值持久化实体
     * @return 基金净值领域模型（不可变 record），输入为 null 时返回 null
     */
    public FundNav toDomain(FundNavEntity entity) {
        if (entity == null) return null;
        return new FundNav(
                entity.getId(),
                entity.getFundCode(),
                entity.getNavDate(),
                entity.getUnitNav(),
                entity.getCumNav(),
                entity.getDailyReturn(),
                entity.getAccReturn()
        );
    }

    /**
     * 将基金净值领域模型转换为持久化实体。
     *
     * @param domain 基金净值领域模型
     * @return 基金净值持久化实体，输入为 null 时返回 null
     */
    public FundNavEntity toNavEntity(FundNav domain) {
        if (domain == null) return null;
        FundNavEntity entity = new FundNavEntity();
        entity.setId(domain.id());
        entity.setFundCode(domain.fundCode());
        entity.setNavDate(domain.navDate());
        entity.setUnitNav(domain.unitNav());
        entity.setCumNav(domain.cumNav());
        entity.setDailyReturn(domain.dailyReturn());
        entity.setAccReturn(domain.accReturn());
        return entity;
    }

    /**
     * 将基金持仓持久化实体转换为领域模型。
     *
     * @param entity 基金持仓持久化实体
     * @return 基金持仓领域模型（不可变 record），输入为 null 时返回 null
     */
    public FundHolding toDomain(FundHoldingEntity entity) {
        if (entity == null) return null;
        return new FundHolding(
                entity.getId(),
                entity.getFundCode(),
                entity.getReportDate(),
                entity.getStockCode(),
                entity.getStockName(),
                entity.getStockMarket(),
                entity.getHoldingRatio(),
                entity.getReportType()
        );
    }

    /**
     * 将基金经理持久化实体转换为领域模型。
     *
     * @param entity 基金经理持久化实体
     * @return 基金经理领域模型（不可变 record），输入为 null 时返回 null
     */
    public FundManager toDomain(FundManagerEntity entity) {
        if (entity == null) return null;
        return new FundManager(
                entity.getId(),
                entity.getManagerId(),
                entity.getManagerName(),
                entity.getCompany(),
                entity.getWorkYears(),
                entity.getEducation(),
                entity.getTotalScale(),
                entity.getBio()
        );
    }

    /**
     * 将 JSON 格式的标签字符串解析为字符串列表。
     * <p>
     * 数据库中 tags 字段存储格式示例：{@code ["大盘","价值","沪深300"]}
     * </p>
     *
     * @param tagsJson JSON 格式的标签字符串
     * @return 标签字符串列表，输入为 null 或空时返回空列表，解析失败时也返回空列表
     */
    private List<String> parseTags(String tagsJson) {
        if (tagsJson == null || tagsJson.isBlank()) return Collections.emptyList();
        try {
            return objectMapper.readValue(tagsJson, new TypeReference<>() {});
        } catch (Exception e) {
            log.warn("Failed to parse tags JSON: {}", tagsJson, e);
            return Collections.emptyList();
        }
    }

    /**
     * 将字符串列表序列化为 JSON 格式的标签字符串，用于存入数据库。
     *
     * @param tags 标签字符串列表
     * @return JSON 格式的字符串，输入为 null 或空时返回 null，序列化失败时也返回 null
     */
    private String writeTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) return null;
        try {
            return objectMapper.writeValueAsString(tags);
        } catch (Exception e) {
            log.warn("Failed to write tags JSON", e);
            return null;
        }
    }
}
