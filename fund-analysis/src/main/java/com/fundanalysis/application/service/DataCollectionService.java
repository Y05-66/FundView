package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.domain.model.FundInfo;
import com.fundanalysis.domain.model.FundNav;
import com.fundanalysis.infrastructure.persistence.converter.FundEntityConverter;
import com.fundanalysis.domain.model.FundHolding;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundHoldingEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundHoldingMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Service
@RequiredArgsConstructor
public class DataCollectionService {

    private final FundDataSourcePort dataSource;
    private final List<FundDataSourcePort> dataSources;
    private final FundInfoMapper fundInfoMapper;
    private final FundNavMapper fundNavMapper;
    private final FundHoldingMapper fundHoldingMapper;
    private final FundEntityConverter converter;

    // Track collection status
    private final Map<String, String> collectionStatus = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicBoolean isCollecting = new java.util.concurrent.atomic.AtomicBoolean(false);
    private final java.util.concurrent.atomic.AtomicBoolean isNavCollecting = new java.util.concurrent.atomic.AtomicBoolean(false);

    /**
     * Fetch all fund info and save to database
     */
    @Transactional
    public int collectAllFundInfo() {
        if (!isCollecting.compareAndSet(false, true)) {
            log.warn("Fund info collection already in progress");
            return 0;
        }
        collectionStatus.put("fund_info", "RUNNING");

        try {
            log.info("Starting fund info collection...");
            List<FundInfo> funds = dataSource.fetchAllFundInfo();

            if (funds.isEmpty()) {
                log.warn("No funds fetched from data source");
                collectionStatus.put("fund_info", "FAILED");
                return 0;
            }

            AtomicInteger saved = new AtomicInteger(0);
            AtomicInteger updated = new AtomicInteger(0);

            for (FundInfo fund : funds) {
                try {
                    FundInfoEntity existing = fundInfoMapper.selectOne(
                            new QueryWrapper<FundInfoEntity>().eq("fund_code", fund.fundCode()));

                    if (existing != null) {
                        // Update existing record
                        existing.setFundName(fund.fundName());
                        existing.setFundType(fund.fundType());
                        existing.setFundSubType(fund.fundSubType());
                        fundInfoMapper.updateById(existing);
                        updated.incrementAndGet();
                    } else {
                        // Insert new record
                        FundInfoEntity entity = new FundInfoEntity();
                        entity.setFundCode(fund.fundCode());
                        entity.setFundName(fund.fundName());
                        entity.setFundType(fund.fundType());
                        entity.setFundSubType(fund.fundSubType());
                        entity.setStatus(1);
                        fundInfoMapper.insert(entity);
                        saved.incrementAndGet();
                    }
                } catch (Exception e) {
                    log.debug("Failed to save fund {}: {}", fund.fundCode(), e.getMessage());
                }
            }

            log.info("Fund info collection completed. New: {}, Updated: {}", saved.get(), updated.get());
            collectionStatus.put("fund_info", "SUCCESS");
            return saved.get() + updated.get();
        } catch (Exception e) {
            log.error("Fund info collection failed", e);
            collectionStatus.put("fund_info", "FAILED");
            return 0;
        } finally {
            isCollecting.set(false);
        }
    }

    /**
     * Collect NAV data for top funds (by net asset)
     */
    public void collectTopFundsNav(int limit) {
        if (!isNavCollecting.compareAndSet(false, true)) {
            log.warn("NAV collection already in progress");
            return;
        }
        collectionStatus.put("nav", "RUNNING");

        try {
            log.info("Starting NAV collection for top {} funds...", limit);

            List<FundInfoEntity> funds = fundInfoMapper.selectList(
                    new QueryWrapper<FundInfoEntity>()
                            .eq("status", 1)
                            .orderByDesc("net_asset")
                            .last("LIMIT " + limit));

            AtomicInteger success = new AtomicInteger(0);
            AtomicInteger failed = new AtomicInteger(0);

            for (FundInfoEntity fund : funds) {
                try {
                    LocalDate startDate = getLatestNavDate(fund.getFundCode());
                    List<FundNav> navList = dataSource.fetchNavHistory(fund.getFundCode(), startDate);

                    if (!navList.isEmpty()) {
                        saveNavData(navList);
                        success.incrementAndGet();
                        log.debug("Saved {} NAV records for {}", navList.size(), fund.getFundCode());
                    }

                    // Rate limiting
                    Thread.sleep(200);
                } catch (Exception e) {
                    failed.incrementAndGet();
                    log.debug("Failed to collect NAV for {}: {}", fund.getFundCode(), e.getMessage());
                }
            }

            log.info("NAV collection completed. Success: {}, Failed: {}", success.get(), failed.get());
            collectionStatus.put("nav", "SUCCESS");
        } catch (Exception e) {
            log.error("NAV collection failed", e);
            collectionStatus.put("nav", "FAILED");
        } finally {
            isNavCollecting.set(false);
        }
    }

    /**
     * Collect NAV data for a specific fund
     */
    public int collectFundNav(String fundCode) {
        return collectFundNav(fundCode, false);
    }

    /**
     * Collect NAV data for a specific fund
     * @param forceFullFetch if true, fetch from 5 years ago regardless of existing data
     */
    public int collectFundNav(String fundCode, boolean forceFullFetch) {
        LocalDate startDate = forceFullFetch ? LocalDate.now().minusYears(5) : getLatestNavDate(fundCode);
        return collectFundNav(fundCode, startDate);
    }

    /**
     * Collect NAV data for a specific fund from a given start date
     * @param fundCode fund code
     * @param startDate start date for data collection
     * @return number of records collected
     */
    public int collectFundNav(String fundCode, LocalDate startDate) {
        try {
            List<FundNav> navList = dataSource.fetchNavHistory(fundCode, startDate);

            if (!navList.isEmpty()) {
                saveNavData(navList);
                log.info("Saved {} NAV records for {} from {}", navList.size(), fundCode, startDate);
            }
            return navList.size();
        } catch (Exception e) {
            log.error("Failed to collect NAV for {}", fundCode, e);
            return 0;
        }
    }

    /**
     * Collect holdings data for a specific fund
     */
    public int collectFundHoldings(String fundCode) {
        try {
            List<FundHolding> holdings = dataSource.fetchHoldings(fundCode, null);

            if (!holdings.isEmpty()) {
                for (FundHolding holding : holdings) {
                    try {
                        FundHoldingEntity existing = fundHoldingMapper.selectOne(
                                new QueryWrapper<FundHoldingEntity>()
                                        .eq("fund_code", holding.fundCode())
                                        .eq("stock_code", holding.stockCode())
                                        .eq("report_date", holding.reportDate()));

                        if (existing == null) {
                            FundHoldingEntity entity = new FundHoldingEntity();
                            entity.setFundCode(holding.fundCode());
                            entity.setStockCode(holding.stockCode());
                            entity.setStockName(holding.stockName());
                            entity.setStockMarket(holding.stockMarket());
                            entity.setHoldingRatio(holding.holdingRatio());
                            entity.setReportDate(holding.reportDate());
                            entity.setReportType(holding.reportType());
                            fundHoldingMapper.insert(entity);
                        }
                    } catch (Exception e) {
                        log.debug("Failed to save holding for {} - {}: {}", fundCode, holding.stockCode(), e.getMessage());
                    }
                }
                log.info("Saved {} holdings for fund {}", holdings.size(), fundCode);
            }
            return holdings.size();
        } catch (Exception e) {
            log.error("Failed to collect holdings for fund {}", fundCode, e);
            return 0;
        }
    }

    /**
     * Collect fund detail info (setup date, manage company, fee rates, etc.)
     */
    public boolean collectFundDetail(String fundCode) {
        try {
            FundDataSourcePort dataSource = dataSources.stream()
                    .filter(FundDataSourcePort::isAvailable)
                    .min((a, b) -> a.priority() - b.priority())
                    .orElse(null);
            if (dataSource == null) return false;

            Map<String, String> detail = dataSource.fetchFundDetail(fundCode);
            if (detail.isEmpty()) return false;

            FundInfoEntity existing = fundInfoMapper.selectOne(
                    new QueryWrapper<FundInfoEntity>().eq("fund_code", fundCode));
            if (existing == null) return false;

            if (detail.containsKey("setupDate")) {
                existing.setSetupDate(LocalDate.parse(detail.get("setupDate")));
            }
            if (detail.containsKey("manageCompany")) {
                existing.setManageCompany(detail.get("manageCompany"));
            }
            if (detail.containsKey("custodian")) {
                existing.setCustodian(detail.get("custodian"));
            }
            if (detail.containsKey("manageFeeRate")) {
                existing.setManageFeeRate(new java.math.BigDecimal(detail.get("manageFeeRate")).divide(new java.math.BigDecimal("100"), 6, java.math.RoundingMode.HALF_UP));
            }
            if (detail.containsKey("custodianFeeRate")) {
                existing.setCustodianFeeRate(new java.math.BigDecimal(detail.get("custodianFeeRate")).divide(new java.math.BigDecimal("100"), 6, java.math.RoundingMode.HALF_UP));
            }
            if (detail.containsKey("purchaseFeeRate")) {
                existing.setPurchaseFeeRate(new java.math.BigDecimal(detail.get("purchaseFeeRate")).divide(new java.math.BigDecimal("100"), 6, java.math.RoundingMode.HALF_UP));
            }
            if (detail.containsKey("totalShares")) {
                existing.setTotalShares(new java.math.BigDecimal(detail.get("totalShares")));
            }
            if (detail.containsKey("netAsset")) {
                existing.setNetAsset(new java.math.BigDecimal(detail.get("netAsset")));
            }

            fundInfoMapper.updateById(existing);
            log.info("Updated fund detail for {}", fundCode);
            return true;
        } catch (Exception e) {
            log.error("Failed to collect fund detail for {}", fundCode, e);
            return false;
        }
    }

    /**
     * Get collection status
     */
    public Map<String, String> getCollectionStatus() {
        return new ConcurrentHashMap<>(collectionStatus);
    }

    /**
     * Check if collection is in progress
     */
    public boolean isCollecting() {
        return isCollecting.get() || isNavCollecting.get();
    }

    /**
     * Get fund statistics
     */
    public Map<String, Object> getStatistics() {
        Long totalFunds = fundInfoMapper.selectCount(null);
        Long totalNav = fundNavMapper.selectCount(null);

        // Count by type
        List<FundInfoEntity> allFunds = fundInfoMapper.selectList(null);
        Map<Integer, Long> byType = allFunds.stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        FundInfoEntity::getFundType,
                        java.util.stream.Collectors.counting()));

        return Map.of(
                "totalFunds", totalFunds,
                "totalNavRecords", totalNav,
                "fundsByType", byType,
                "collectionStatus", collectionStatus
        );
    }

    private LocalDate getLatestNavDate(String fundCode) {
        QueryWrapper<FundNavEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("fund_code", fundCode)
                .orderByDesc("nav_date")
                .last("LIMIT 1");
        FundNavEntity latest = fundNavMapper.selectOne(wrapper);
        return latest != null ? latest.getNavDate().plusDays(1) : LocalDate.now().minusYears(5);
    }

    private void saveNavData(List<FundNav> navList) {
        for (FundNav nav : navList) {
            try {
                FundNavEntity existing = fundNavMapper.selectOne(
                        new QueryWrapper<FundNavEntity>()
                                .eq("fund_code", nav.fundCode())
                                .eq("nav_date", nav.navDate()));

                if (existing != null) {
                    // Update existing record, preserve is_estimate flag
                    // 不要覆盖 is_estimate，由调度器单独管理估值/实际标记
                    existing.setUnitNav(nav.unitNav());
                    existing.setCumNav(nav.cumNav());
                    existing.setDailyReturn(nav.dailyReturn());
                    fundNavMapper.updateById(existing);
                } else {
                    FundNavEntity entity = new FundNavEntity();
                    entity.setFundCode(nav.fundCode());
                    entity.setNavDate(nav.navDate());
                    entity.setUnitNav(nav.unitNav());
                    entity.setCumNav(nav.cumNav());
                    entity.setDailyReturn(nav.dailyReturn());
                    entity.setIsEstimate(1); // 新记录默认标记为估值
                    fundNavMapper.insert(entity);
                }
            } catch (Exception e) {
                log.debug("Failed to save NAV for {} on {}: {}", nav.fundCode(), nav.navDate(), e.getMessage());
            }
        }
    }

    // Scheduled tasks
    @Scheduled(cron = "0 0 16 * * MON-FRI") // Every weekday at 4 PM
    public void scheduledNavCollection() {
        log.info("Starting scheduled NAV collection...");
        collectTopFundsNav(500);
    }

    @Scheduled(cron = "0 0 8 * * *") // Every day at 8 AM
    public void scheduledFundInfoSync() {
        log.info("Starting scheduled fund info sync...");
        collectAllFundInfo();
    }
}
