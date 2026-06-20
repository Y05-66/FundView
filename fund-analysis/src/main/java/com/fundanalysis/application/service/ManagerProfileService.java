package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.api.dto.ManagerProfileDto;
import com.fundanalysis.api.web.ResourceNotFoundException;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundManagerEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundManagerMapEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundManagerMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundManagerMapMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 基金经理画像服务
 * <p>
 * 提供基金经理的综合画像分析，包括基本信息、管理规模、业绩指标和管理基金列表。
 * 支持单个经理画像查询、业绩曲线计算和多经理对比。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ManagerProfileService {

    /** 基金经理 Mapper */
    private final FundManagerMapper fundManagerMapper;
    /** 基金经理映射 Mapper */
    private final FundManagerMapMapper fundManagerMapMapper;
    /** 基金信息 Mapper */
    private final FundInfoMapper fundInfoMapper;
    /** 基金净值 Mapper */
    private final FundNavMapper fundNavMapper;

    /**
     * 获取基金经理画像
     * <p>
     * 查询经理基本信息、关联基金列表，并计算汇总指标（总规模、基金数量、年化收益等）。
     * </p>
     *
     * @param managerId 经理ID（对应 fund_manager 表的 id 字段）
     * @return 经理画像DTO
     */
    public ManagerProfileDto getManagerProfile(Long managerId) {
        log.info("获取基金经理画像，经理ID: {}", managerId);

        // 1. 查询经理基本信息
        FundManagerEntity manager = fundManagerMapper.selectById(managerId);
        if (manager == null) {
            throw new ResourceNotFoundException("基金经理", String.valueOf(managerId));
        }

        // 2. 查询经理管理的基金映射关系（现任）
        List<FundManagerMapEntity> mappings = fundManagerMapMapper.selectList(
                new QueryWrapper<FundManagerMapEntity>()
                        .eq("manager_id", manager.getManagerId())
                        .eq("is_current", 1));

        // 3. 获取关联基金信息
        List<String> fundCodes = mappings.stream()
                .map(FundManagerMapEntity::getFundCode)
                .collect(Collectors.toList());

        List<ManagerProfileDto.ManagerFundItem> fundItems = new ArrayList<>();
        BigDecimal totalScale = BigDecimal.ZERO;
        BigDecimal weightedReturn = BigDecimal.ZERO;
        BigDecimal totalWeight = BigDecimal.ZERO;

        if (!fundCodes.isEmpty()) {
            // 批量查询基金信息
            List<FundInfoEntity> fundInfoList = fundInfoMapper.selectList(
                    new QueryWrapper<FundInfoEntity>()
                            .in("fund_code", fundCodes));

            Map<String, FundInfoEntity> fundInfoMap = fundInfoList.stream()
                    .collect(Collectors.toMap(FundInfoEntity::getFundCode, f -> f));

            // 批量查询近1年和近3年收益率
            Map<String, BigDecimal> return1yMap = getPeriodReturns(fundCodes, 365);
            Map<String, BigDecimal> return3yMap = getPeriodReturns(fundCodes, 1095);

            for (String fundCode : fundCodes) {
                FundInfoEntity fundInfo = fundInfoMap.get(fundCode);
                if (fundInfo == null) {
                    continue;
                }

                BigDecimal scale = fundInfo.getNetAsset() != null ? fundInfo.getNetAsset() : BigDecimal.ZERO;
                BigDecimal return1y = return1yMap.get(fundCode);
                BigDecimal return3y = return3yMap.get(fundCode);

                fundItems.add(ManagerProfileDto.ManagerFundItem.builder()
                        .fundCode(fundCode)
                        .fundName(fundInfo.getFundName())
                        .fundType(fundInfo.getFundType())
                        .scale(scale)
                        .return1y(return1y)
                        .return3y(return3y)
                        .build());

                totalScale = totalScale.add(scale);

                // 用规模加权计算平均收益率
                if (return1y != null && scale.compareTo(BigDecimal.ZERO) > 0) {
                    weightedReturn = weightedReturn.add(return1y.multiply(scale));
                    totalWeight = totalWeight.add(scale);
                }
            }
        }

        // 4. 计算任职天数
        Integer tenure = null;
        for (FundManagerMapEntity mapping : mappings) {
            if (mapping.getStartDate() != null) {
                long days = ChronoUnit.DAYS.between(mapping.getStartDate(), LocalDate.now());
                if (tenure == null || days > tenure) {
                    tenure = (int) days;
                }
            }
        }

        // 5. 计算年化收益率（规模加权）
        BigDecimal annualizedReturn = null;
        if (totalWeight.compareTo(BigDecimal.ZERO) > 0) {
            annualizedReturn = weightedReturn.divide(totalWeight, 2, RoundingMode.HALF_UP);
        }

        return ManagerProfileDto.builder()
                .managerId(manager.getId())
                .managerName(manager.getManagerName())
                .company(manager.getCompany())
                .tenure(tenure)
                .education(manager.getEducation())
                .totalScale(totalScale)
                .fundCount(fundCodes.size())
                .annualizedReturn(annualizedReturn)
                .excessReturn(null) // 超额收益需要基准数据，暂不计算
                .fundList(fundItems)
                .build();
    }

    /**
     * 获取经理管理基金的加权业绩曲线
     * <p>
     * 取经理管理的最大规模基金的净值曲线作为代表，
     * 按规模加权计算综合净值走势。
     * </p>
     *
     * @param managerId 经理ID
     * @return 业绩曲线数据（日期 → 加权净值）
     */
    public Map<String, Object> getManagerPerformance(Long managerId) {
        log.info("获取基金经理业绩曲线，经理ID: {}", managerId);

        // 1. 查询经理基本信息
        FundManagerEntity manager = fundManagerMapper.selectById(managerId);
        if (manager == null) {
            throw new ResourceNotFoundException("基金经理", String.valueOf(managerId));
        }

        // 2. 查询经理管理的基金
        List<FundManagerMapEntity> mappings = fundManagerMapMapper.selectList(
                new QueryWrapper<FundManagerMapEntity>()
                        .eq("manager_id", manager.getManagerId())
                        .eq("is_current", 1));

        List<String> fundCodes = mappings.stream()
                .map(FundManagerMapEntity::getFundCode)
                .collect(Collectors.toList());

        if (fundCodes.isEmpty()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("managerId", managerId);
            empty.put("managerName", manager.getManagerName());
            empty.put("navCurve", Collections.emptyList());
            return empty;
        }

        // 3. 查询各基金的最新规模，用于加权
        List<FundInfoEntity> fundInfoList = fundInfoMapper.selectList(
                new QueryWrapper<FundInfoEntity>()
                        .in("fund_code", fundCodes));

        Map<String, BigDecimal> scaleMap = fundInfoList.stream()
                .collect(Collectors.toMap(
                        FundInfoEntity::getFundCode,
                        f -> f.getNetAsset() != null ? f.getNetAsset() : BigDecimal.ONE));

        // 4. 查询各基金最近1年的净值数据
        LocalDate startDate = LocalDate.now().minusYears(1);
        List<FundNavEntity> allNavs = fundNavMapper.selectList(
                new QueryWrapper<FundNavEntity>()
                        .in("fund_code", fundCodes)
                        .ge("nav_date", startDate)
                        .eq("is_estimate", 0)
                        .orderByAsc("nav_date"));

        // 5. 按基金分组
        Map<String, List<FundNavEntity>> navByFund = allNavs.stream()
                .collect(Collectors.groupingBy(FundNavEntity::getFundCode));

        // 6. 计算各基金的归一化净值（以第一个净值为基准）
        Map<String, Map<LocalDate, BigDecimal>> normalizedNavs = new LinkedHashMap<>();
        for (String fundCode : fundCodes) {
            List<FundNavEntity> navs = navByFund.getOrDefault(fundCode, Collections.emptyList());
            if (navs.isEmpty()) {
                continue;
            }
            BigDecimal baseNav = navs.get(0).getUnitNav();
            if (baseNav.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            Map<LocalDate, BigDecimal> normalized = new LinkedHashMap<>();
            for (FundNavEntity nav : navs) {
                normalized.put(nav.getNavDate(),
                        nav.getUnitNav().divide(baseNav, 6, RoundingMode.HALF_UP));
            }
            normalizedNavs.put(fundCode, normalized);
        }

        // 7. 按规模加权计算综合净值曲线
        BigDecimal totalWeight = scaleMap.values().stream()
                .filter(s -> normalizedNavs.containsKey(getKeyForScale(scaleMap, s)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // 收集所有日期
        TreeSet<LocalDate> allDates = new TreeSet<>();
        normalizedNavs.values().forEach(m -> allDates.addAll(m.keySet()));

        List<Map<String, Object>> navCurve = new ArrayList<>();
        for (LocalDate date : allDates) {
            BigDecimal weightedNav = BigDecimal.ZERO;
            BigDecimal dateWeight = BigDecimal.ZERO;

            for (Map.Entry<String, Map<LocalDate, BigDecimal>> entry : normalizedNavs.entrySet()) {
                BigDecimal nav = entry.getValue().get(date);
                if (nav != null) {
                    BigDecimal scale = scaleMap.getOrDefault(entry.getKey(), BigDecimal.ONE);
                    weightedNav = weightedNav.add(nav.multiply(scale));
                    dateWeight = dateWeight.add(scale);
                }
            }

            if (dateWeight.compareTo(BigDecimal.ZERO) > 0) {
                Map<String, Object> point = new LinkedHashMap<>();
                point.put("date", date.toString());
                point.put("nav", weightedNav.divide(dateWeight, 4, RoundingMode.HALF_UP));
                navCurve.add(point);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("managerId", managerId);
        result.put("managerName", manager.getManagerName());
        result.put("navCurve", navCurve);
        return result;
    }

    /**
     * 对比多个基金经理
     *
     * @param managerIds 经理ID列表
     * @return 各经理画像对比数据
     */
    public List<ManagerProfileDto> compareManagers(List<Long> managerIds) {
        log.info("对比基金经理，经理IDs: {}", managerIds);

        return managerIds.stream()
                .map(this::getManagerProfile)
                .collect(Collectors.toList());
    }

    /**
     * 批量查询指定周期的收益率
     *
     * @param fundCodes 基金代码列表
     * @param days      周期天数
     * @return 基金代码 → 收益率
     */
    private Map<String, BigDecimal> getPeriodReturns(List<String> fundCodes, int days) {
        Map<String, BigDecimal> resultMap = new HashMap<>();
        if (fundCodes.isEmpty()) {
            return resultMap;
        }

        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(days);

        for (String fundCode : fundCodes) {
            // 获取最新净值
            FundNavEntity latestNav = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", fundCode)
                            .eq("is_estimate", 0)
                            .orderByDesc("nav_date")
                            .last("LIMIT 1"));

            // 获取起始净值
            FundNavEntity startNav = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", fundCode)
                            .le("nav_date", startDate)
                            .eq("is_estimate", 0)
                            .orderByDesc("nav_date")
                            .last("LIMIT 1"));

            if (latestNav != null && startNav != null
                    && startNav.getUnitNav() != null && startNav.getUnitNav().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal returnRate = latestNav.getUnitNav()
                        .subtract(startNav.getUnitNav())
                        .divide(startNav.getUnitNav(), 6, RoundingMode.HALF_UP)
                        .multiply(BigDecimal.valueOf(100))
                        .setScale(2, RoundingMode.HALF_UP);
                resultMap.put(fundCode, returnRate);
            }
        }

        return resultMap;
    }

    /**
     * 辅助方法：从 scaleMap 中反查 fundCode（用于加权计算）
     */
    private String getKeyForScale(Map<String, BigDecimal> scaleMap, BigDecimal value) {
        for (Map.Entry<String, BigDecimal> entry : scaleMap.entrySet()) {
            if (entry.getValue().equals(value)) {
                return entry.getKey();
            }
        }
        return "";
    }
}
