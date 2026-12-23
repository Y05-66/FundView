package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.api.dto.FundInfoDto;
import com.fundanalysis.api.web.DataUpdateWebSocketHandler;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.common.util.TradingDayUtil.UsSession;
import com.fundanalysis.config.FundAnalysisProperties;
import com.fundanalysis.domain.model.FundNav;
import com.fundanalysis.infrastructure.dataprovider.TiantianFundDataSourceAdapter;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundHoldingEntity;
import com.fundanalysis.infrastructure.persistence.entity.UserWatchlistEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundHoldingMapper;
import com.fundanalysis.infrastructure.persistence.mapper.UserWatchlistMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * 数据调度服务
 * <p>负责基金数据的定时采集、缓存管理和异步更新，是系统数据流的核心调度器。</p>
 *
 * <p>主要职责：</p>
 * <ul>
 *   <li>交易日实时估值更新（9:25-19:00，每30秒从东方财富排行榜API获取涨幅数据）</li>
 *   <li>收盘后实际净值抓取（19:00-22:00，批量API校正估值数据）</li>
 *   <li>QDII基金专用更新（基于腾讯API + 持仓自主估值，支持美股开盘实时跟踪）</li>
 *   <li>大盘指数行情刷新（每5秒）</li>
 *   <li>午夜缓存清理（重置基金详情、删除过期NAV、清理持仓数据）</li>
 *   <li>每日定投执行与买入确认</li>
 *   <li>启动时自动校验节假日数据完整性并补充缺失的历史NAV</li>
 * </ul>
 *
 * @see FundDataSourcePort
 * @see TradingDayUtil
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DataSchedulerService {

    private static final com.fasterxml.jackson.databind.ObjectMapper objectMapper =
            new com.fasterxml.jackson.databind.ObjectMapper();

    /** 共享 HTTP 客户端实例，避免每次请求创建新连接池（之前每次调用都 new HttpClient 导致资源泄漏） */
    private static final java.net.http.HttpClient HTTP_CLIENT = java.net.http.HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(15))
            .build();

    private final FundDataSourcePort dataSource;
    private final TiantianFundDataSourceAdapter eastMoneyAdapter;
    private final FundInfoMapper fundInfoMapper;
    private final FundNavMapper fundNavMapper;
    private final FundHoldingMapper fundHoldingMapper;
    private final UserWatchlistMapper watchlistMapper;
    private final TradingDayUtil tradingDayUtil;
    private final DataUpdateWebSocketHandler dataUpdateWebSocketHandler;
    private final PurchaseConfirmationService purchaseConfirmationService;
    private final FundMarketRegionService fundMarketRegionService;
    private final com.fundanalysis.common.util.RedisCacheService redisCacheService;
    /** 外部配置（QDII 基金名称关键词等，代码不写死业务数据） */
    private final FundAnalysisProperties fundAnalysisProperties;

    /**
     * 构建 QDII/海外基金识别条件。
     * <p>关键词来自外部配置 fund.analysis.ranking.qdii-fund-name-keywords，
     * 用于识别需要专用更新的 QDII/海外基金（类型=7 或名称含关键词）。</p>
     */
    private QueryWrapper<FundInfoEntity> buildQdiiFundWrapper(boolean selectCodeOnly) {
        QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
        wrapper.and(w -> {
            w.eq("fund_type", 7);
            for (String keyword : fundAnalysisProperties.getRanking().getQdiiFundNameKeywords()) {
                w.or().like("fund_name", keyword);
            }
        });
        if (selectCodeOnly) {
            wrapper.select("fund_code");
        }
        return wrapper;
    }

    /** 自选基金服务 - 延迟注入避免循环依赖 */
    private WatchlistService watchlistService;

    @Autowired
    public void setWatchlistService(@Lazy WatchlistService watchlistService) {
        this.watchlistService = watchlistService;
    }

    /** 基金数据服务 - 延迟注入避免循环依赖（用于QDII基金自主估值计算） */
    private FundDataService fundDataService;

    @Autowired
    public void setFundDataService(@Lazy FundDataService fundDataService) {
        this.fundDataService = fundDataService;
    }

    /** QDII估值计算共享线程池（避免每10秒创建/销毁线程池） */
    private final java.util.concurrent.ExecutorService qdiiExecutor =
            java.util.concurrent.Executors.newFixedThreadPool(10, r -> {
                Thread t = new Thread(r, "qdii-estimate-" + System.currentTimeMillis());
                t.setDaemon(true);
                return t;
            });

    @jakarta.annotation.PreDestroy
    public void destroy() {
        qdiiExecutor.shutdown();
        try {
            if (!qdiiExecutor.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)) {
                qdiiExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            qdiiExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 估值数据内存缓存
     * <p>key 为基金代码，value 为估值数据 Map。使用 ConcurrentHashMap 保证多线程安全。</p>
     */
    private final Map<String, Map<String, String>> estimateCache = new ConcurrentHashMap<>();

    /**
     * 实时更新状态标志
     * <p>使用 AtomicBoolean 替代 volatile boolean，通过 compareAndSet() 原子操作
     * 防止 TOCTOU（Time-of-Check-to-Time-of-Use）竞态条件。
     * 确保同一时刻只有一个线程执行数据更新任务。</p>
     */
    private final AtomicBoolean isUpdatingDailyNav = new AtomicBoolean(false);

    /** 最近一次数据更新时间 */
    private volatile LocalDateTime lastDailyNavUpdate = null;

    /**
     * 清理过期数据：删除与前一天数据相同的今日记录
     *
     * <p>当东方财富API还没更新今天的数据时，系统可能会把昨天的数据当成今天的数据存储。
     * 此方法检查今日数据是否与昨日相同，如果相同则删除今日数据。</p>
     *
     * @return 删除的记录数
     */
    public int clearStaleData() {
        LocalDate today = LocalDate.now();
        LocalDate yesterday = tradingDayUtil.getPreviousTradingDay(today);
        log.info("清理过期数据: today={}, yesterday={}", today, yesterday);

        int deleted = 0;

        // 查询今日和昨日的数据
        QueryWrapper<FundNavEntity> todayWrapper = new QueryWrapper<>();
        todayWrapper.eq("nav_date", today);
        List<FundNavEntity> todayRecords = fundNavMapper.selectList(todayWrapper);

        QueryWrapper<FundNavEntity> yesterdayWrapper = new QueryWrapper<>();
        yesterdayWrapper.eq("nav_date", yesterday);
        List<FundNavEntity> yesterdayRecords = fundNavMapper.selectList(yesterdayWrapper);

        // 构建昨日数据Map
        Map<String, FundNavEntity> yesterdayMap = new HashMap<>();
        for (FundNavEntity record : yesterdayRecords) {
            yesterdayMap.put(record.getFundCode(), record);
        }

        // 检查今日数据是否与昨日相同
        for (FundNavEntity todayRecord : todayRecords) {
            FundNavEntity yesterdayRecord = yesterdayMap.get(todayRecord.getFundCode());
            if (yesterdayRecord != null) {
                // 如果今日和昨日的涨幅相同，说明是过期数据
                if (todayRecord.getDailyReturn() != null && yesterdayRecord.getDailyReturn() != null
                        && todayRecord.getDailyReturn().compareTo(yesterdayRecord.getDailyReturn()) == 0) {
                    fundNavMapper.deleteById(todayRecord.getId());
                    deleted++;
                }
            }
        }

        log.info("清理过期数据完成: 删除 {} 条记录", deleted);
        return deleted;
    }

    /**
     * 清理异常 NAV 数据
     *
     * <p>修复之前因排行榜 API 不返回 unitNav 而用前一天值填充导致的错误数据链。
     * 货币基金的 unit_nav 应该在 0.9-1.1 之间，其他基金通常 > 0.1。</p>
     *
     * <p>清理策略：</p>
     * <ul>
     *   <li>货币基金：unit_nav < 0.5 或 > 2.0 视为异常，设为 null</li>
     *   <li>其他基金：unit_nav < 0.01 视为异常，设为 null</li>
     *   <li>只清理最近 40 天的数据（更早的数据会被午夜清理任务删除）</li>
     * </ul>
     *
     * @return 清理的记录数
     */
    public int cleanupIncorrectNavData() {
        LocalDate cutoff = LocalDate.now().minusDays(40);
        log.info("清理异常 NAV 数据: cutoffDate={}", cutoff);

        int cleaned = 0;

        // 1. 清理货币基金的异常 NAV（unit_nav < 0.5 或 > 2.0）
        QueryWrapper<FundNavEntity> moneyFundWrapper = new QueryWrapper<>();
        moneyFundWrapper.ge("nav_date", cutoff)
                .inSql("fund_code", "SELECT fund_code FROM fund_info WHERE fund_type = 4")
                .and(w -> w.lt("unit_nav", 0.5).or().gt("unit_nav", 2.0));
        List<FundNavEntity> abnormalMoneyFunds = fundNavMapper.selectList(moneyFundWrapper);
        for (FundNavEntity nav : abnormalMoneyFunds) {
            nav.setUnitNav(null);
            fundNavMapper.updateById(nav);
            cleaned++;
        }
        if (cleaned > 0) {
            log.info("清理货币基金异常 NAV: {} 条", cleaned);
        }

        // 2. 清理其他基金的异常 NAV（unit_nav < 0.01）
        int otherCleaned = 0;
        QueryWrapper<FundNavEntity> otherFundWrapper = new QueryWrapper<>();
        otherFundWrapper.ge("nav_date", cutoff)
                .inSql("fund_code", "SELECT fund_code FROM fund_info WHERE fund_type != 4")
                .lt("unit_nav", 0.01)
                .isNotNull("unit_nav");
        List<FundNavEntity> abnormalOtherFunds = fundNavMapper.selectList(otherFundWrapper);
        for (FundNavEntity nav : abnormalOtherFunds) {
            nav.setUnitNav(null);
            fundNavMapper.updateById(nav);
            otherCleaned++;
        }
        if (otherCleaned > 0) {
            log.info("清理其他基金异常 NAV: {} 条", otherCleaned);
        }

        int totalCleaned = cleaned + otherCleaned;
        if (totalCleaned > 0) {
            log.info("清理异常 NAV 数据完成: 共 {} 条", totalCleaned);
        }
        return totalCleaned;
    }

    /**
     * Midnight cache clearing: reset fund detail data and old NAV records.
     * Preserves user_watchlist, basic fund_info, and recent NAV (last 40 days)
     * so that period return calculations (1w, 1m, etc.) still work.
     *
     * 注意：各步骤独立执行，中途失败不影响已完成的步骤
     */
    @Scheduled(cron = "0 0 0 * * *")
    public void clearCacheAtMidnight() {
        LocalDate today = LocalDate.now();
        boolean isTradingDay = tradingDayUtil.isTradingDay(today);
        log.info("Starting midnight cache clearing... today={}, isTradingDay={}", today, isTradingDay);

        try {
            // 0. 补缺节假日数据（当年 + 次年），仅当缓存缺失时才请求远程 API
            try {
                int ensured = tradingDayUtil.ensureHolidayDataAvailable();
                if (ensured > 0) {
                    log.info("节假日数据兜底补缺完成: {} 个年份", ensured);
                }
            } catch (Exception e) {
                log.warn("节假日数据补缺失败（不影响运行，回退到静态数据）: {}", e.getMessage());
            }
            // 1. 如果今天是交易日，清除前一天的实际涨幅数据，让系统显示当天的估值
            //    如果今天不是交易日（周末/节假日），保留上一个交易日的实际涨幅，用户可以查看
            if (isTradingDay) {
                LocalDate prevTradingDay = tradingDayUtil.getPreviousTradingDay(today);
                QueryWrapper<FundNavEntity> prevDayWrapper = new QueryWrapper<>();
                prevDayWrapper.eq("nav_date", prevTradingDay).eq("is_estimate", 0);
                int deleted = fundNavMapper.delete(prevDayWrapper);
                log.info("今天是交易日，清除上一个交易日({})的实际涨幅数据 {} 条", prevTradingDay, deleted);
            } else {
                log.info("今天不是交易日，保留上一个交易日的实际涨幅数据供用户查看");
            }

            // 2. 清除今天残留的估值数据（防止昨天的估值干扰），只删除估值数据，保留实际净值
            QueryWrapper<FundNavEntity> todayEstWrapper = new QueryWrapper<>();
            todayEstWrapper.eq("nav_date", today).eq("is_estimate", 1);
            int todayDeleted = fundNavMapper.delete(todayEstWrapper);
            log.info("清除今天({})残留数据 {} 条", today, todayDeleted);

            // 3. Reset fund detail fields to NULL (keep code, name, type, status)
            //    使用 UpdateWrapper.set() 直接设置 NULL，避免 MyBatis-Plus 默认跳过 null 字段的问题
            com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<FundInfoEntity> resetWrapper =
                    new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<>();
            resetWrapper.isNotNull("setup_date")
                    .or().isNotNull("manage_company")
                    .or().isNotNull("custodian")
                    .or().isNotNull("net_asset")
                    .or().isNotNull("manage_fee_rate")
                    .or().isNotNull("custodian_fee_rate")
                    .or().isNotNull("total_shares");
            resetWrapper.set("setup_date", null)
                    .set("manage_company", null)
                    .set("custodian", null)
                    .set("manage_fee_rate", null)
                    .set("custodian_fee_rate", null)
                    .set("total_shares", null)
                    .set("net_asset", null);
            int resetCount = fundInfoMapper.update(null, resetWrapper);
            log.info("Reset detail fields for {} funds", resetCount);

            // 4. 删除超过一年的旧NAV记录（保留近365天，足够计算1周/1月/3月/6月/1年收益）
            //    每天自动滚动清理，随着新数据积累，历史数据会逐渐补充完整
            LocalDate cutoff = LocalDate.now().minusDays(365);
            QueryWrapper<FundNavEntity> oldNavWrapper = new QueryWrapper<>();
            oldNavWrapper.lt("nav_date", cutoff);
            int navDeleted = fundNavMapper.delete(oldNavWrapper);
            log.info("删除 {} 条旧NAV记录（{}之前的数据）", navDeleted, cutoff);

            // 5. Delete all holding records
            int holdingDeleted = fundHoldingMapper.delete(null);
            log.info("Deleted {} holding records", holdingDeleted);

            // 6. Clear estimate cache
            estimateCache.clear();
            log.info("Cleared estimate cache");

            log.info("Midnight cache clearing completed");
        } catch (Exception e) {
            log.error("Midnight cache clearing failed", e);
        }
    }

    /**
     * 每年 11 月强制刷新次年节假日数据
     *
     * <p>国务院办公厅通常在每年 10-11 月发布次年节假日安排通知。
     * 本任务在每年 11 月逐日尝试强制刷新次年数据，发布后首次运行即自动生效，
     * 之后因内存与 Redis 缓存命中而不再重复请求。</p>
     */
    @Scheduled(cron = "0 0 4 1-30 11 *")
    public void refreshNextYearHolidays() {
        LocalDate now = LocalDate.now();
        int nextYear = now.getYear() + 1;
        try {
            int refreshed = tradingDayUtil.refreshHolidayData(nextYear);
            log.info("11月节假日数据刷新任务: {}年 刷新结果={}", nextYear, refreshed > 0 ? "成功" : "失败");
        } catch (Exception e) {
            log.warn("11月节假日数据刷新失败（不影响运行，回退到静态数据）: {}", e.getMessage());
        }
    }

    /**
     * 验证节假日数据完整性
     *
     * <p>系统启动时检查当前年份的节假日数据是否已获取。
     * 节假日数据由 {@code HolidayApiClient} 自动从远程 API 获取，
     * 若获取失败则回退到内置静态数据。数据缺失时记录警告日志。</p>
     */
    private void validateHolidayData() {
        int currentYear = LocalDate.now().getYear();

        // 检查当前年份的节假日数据
        if (!tradingDayUtil.isHolidayDataAvailable(currentYear)) {
            log.warn("========================================");
            log.warn("警告: {}年节假日数据获取失败！", currentYear);
            log.warn("远程 API 不可用且无静态兜底数据");
            log.warn("数据来源: https://timor.tech (自动获取) / https://www.gov.cn (国务院办公厅)");
            log.warn("========================================");
        } else {
            int holidayCount = tradingDayUtil.getHolidayCount(currentYear);
            int specialDayCount = tradingDayUtil.getSpecialWorkingDayCount(currentYear);
            log.info("节假日数据验证通过: {}年, 法定节假日{}天, 调休工作日{}天",
                    currentYear, holidayCount, specialDayCount);
        }

        // 检查下一年的节假日数据（提前提醒）
        int nextYear = currentYear + 1;
        if (!tradingDayUtil.isHolidayDataAvailable(nextYear)) {
            log.info("提示: {}年节假日数据尚未获取，将在国务院发布安排后自动刷新", nextYear);
        }
    }

    /**
     * Startup auto-refresh: check if today's data exists and trigger refresh if needed.
     * This handles the case where the app starts outside scheduled task windows (e.g., after 15:15).
     * After market close (15:15), always refresh to get actual daily returns instead of stale estimates.
     */
    @PostConstruct
    public void startupAutoRefresh() {
        log.info("Running startup auto-refresh check...");

        // 预热热门基金缓存：rankhandler 冷连接首次请求约 2s，启动时先预热避免首屏白等（非交易日同样需要）
        CompletableFuture.runAsync(() -> {
            try {
                List<FundInfoDto> hot = fundDataService.listHotFunds(20);
                log.info("Startup preloaded hot funds cache: {} 只", hot == null ? 0 : hot.size());
            } catch (Exception e) {
                log.warn("启动预热热门基金缓存失败: {}", e.getMessage());
            }
        });

        // 验证节假日数据完整性
        validateHolidayData();

        // 清理异常 NAV 数据（修复之前因排行榜 API 不返回 unitNav 导致的错误数据）
        try {
            int cleaned = cleanupIncorrectNavData();
            if (cleaned > 0) {
                log.info("启动时清理异常 NAV 数据: {} 条", cleaned);
            }
        } catch (Exception e) {
            log.warn("清理异常 NAV 数据失败: {}", e.getMessage());
        }

        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now();

        // 非交易日不刷新
        if (!tradingDayUtil.isTradingDay(today)) {
            log.info("非交易日 ({}), 跳过启动刷新", today);
            return;
        }

        try {
            // 如果在估值时间段（9:25-19:00），检查是否需要启动估值更新
            if (tradingDayUtil.isEstimateTimeWindow()) {
                // Check if we have estimate data for today
                QueryWrapper<FundNavEntity> todayWrapper = new QueryWrapper<>();
                todayWrapper.eq("nav_date", today).eq("is_estimate", 1);
                long estimateCount = fundNavMapper.selectCount(todayWrapper);

                if (estimateCount == 0) {
                    log.info("在估值时间段但没有估值数据，开始抓取初始估值...");
                    refreshDailyNavRanking(true);
                } else {
                    log.info("在估值时间段，找到 {} 条估值记录，调度器将处理更新", estimateCount);
                }
            }
            // 如果在实际涨幅时间段（19:00-22:00），异步抓取实际涨幅（不阻塞启动）
            else if (tradingDayUtil.isActualNavTimeWindow()) {
                log.info("在实际涨幅时间段 (19:00-22:00)，异步开始抓取实际涨幅...");
                CompletableFuture.runAsync(() -> {
                    try {
                        fetchActualNavAfterClose();
                    } catch (Exception e) {
                        log.error("Startup actual NAV fetch failed", e);
                    }
                });
            }
            // 其他时间（开盘前、收盘后15:00-19:00）
            else {
                log.info("当前时间 ({}) 不在抓取窗口内", now);
            }

            log.info("Startup auto-refresh completed");
        } catch (Exception e) {
            log.error("Startup auto-refresh failed", e);
        }

        // 异步更新基金投资区域（不阻塞启动）
        CompletableFuture.runAsync(() -> {
            try {
                fundMarketRegionService.batchUpdateMarketRegion();
            } catch (Exception e) {
                log.warn("Startup market region update failed: {}", e.getMessage());
            }
        });

        // 异步填充缺失的历史NAV数据（用于计算周期收益）
        CompletableFuture.runAsync(() -> {
            try {
                fillMissingHistoricalNav();
            } catch (Exception e) {
                log.warn("填充历史NAV数据失败: {}", e.getMessage());
            }
        });
    }

    /**
     * 填充缺失的历史NAV数据（用于计算1周/1月/1年收益）
     *
     * <p>检查数据库中缺少30天前和365天前NAV数据的基金，从东方财富API获取历史数据。</p>
     * <p>每天启动时运行一次，避免频繁调用API。</p>
     */
    private void fillMissingHistoricalNav() {
        LocalDate today = LocalDate.now();
        LocalDate target30d = today.minusDays(30);
        LocalDate target365d = today.minusDays(365);

        // 查询缺少历史NAV数据的基金（只处理股票型和混合型，排除货币型）
        QueryWrapper<FundInfoEntity> fundQuery = new QueryWrapper<>();
        fundQuery.eq("status", 1)
                .in("fund_type", 1, 2, 3, 7) // 股票型、混合型、债券型、QDII
                .select("fund_code");
        List<String> allCodes = fundInfoMapper.selectList(fundQuery).stream()
                .map(FundInfoEntity::getFundCode)
                .toList();

        if (allCodes.isEmpty()) return;

        // 检查哪些基金缺少30天前的数据
        List<String> missing30d = new java.util.ArrayList<>();
        for (String code : allCodes) {
            FundNavEntity nav = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", code)
                            .eq("nav_date", target30d)
                            .last("LIMIT 1"));
            if (nav == null || nav.getUnitNav() == null || nav.getUnitNav().compareTo(java.math.BigDecimal.ZERO) <= 0) {
                missing30d.add(code);
            }
        }

        // 检查哪些基金缺少365天前的数据
        List<String> missing365d = new java.util.ArrayList<>();
        for (String code : allCodes) {
            FundNavEntity nav = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", code)
                            .eq("nav_date", target365d)
                            .last("LIMIT 1"));
            if (nav == null || nav.getUnitNav() == null || nav.getUnitNav().compareTo(java.math.BigDecimal.ZERO) <= 0) {
                missing365d.add(code);
            }
        }

        log.info("历史NAV数据检查: 缺少30天前数据 {} 只基金, 缺少365天前数据 {} 只基金", missing30d.size(), missing365d.size());

        // 限制每次处理的基金数量，避免启动时间过长
        int maxBatch = 100;
        List<LocalDate> targetDates = new java.util.ArrayList<>();
        targetDates.add(target30d);
        targetDates.add(target365d);

        List<String> codesToFetch = new java.util.ArrayList<>();
        codesToFetch.addAll(missing30d.stream().limit(maxBatch).toList());
        codesToFetch.addAll(missing365d.stream().limit(maxBatch).toList());
        codesToFetch = codesToFetch.stream().distinct().limit(maxBatch).toList();

        if (!codesToFetch.isEmpty()) {
            log.info("开始填充 {} 只基金的历史NAV数据...", codesToFetch.size());
            int updated = fetchHistoricalNavForPeriodReturns(codesToFetch, targetDates);
            log.info("填充历史NAV数据完成: 更新 {} 条记录", updated);
        }
    }

    /**
     * Auto-refresh real-time estimates every 5 minutes during trading hours.
     * DISABLED: Replaced by refreshDailyNavRanking (1-minute interval).
     * Kept for reference.
     */
    // @Scheduled(cron = "0 */5 9-14 * * MON-FRI")
    // public void refreshEstimatesDuringTradingHours() { ... }

    /**
     * Real-time daily NAV update: fetch top funds by daily return from East Money every 5 seconds.
     * Persists dailyReturn to fund_nav so the leaderboard always shows latest data.
     * During trading hours (9:25-19:00): marks data as estimate (is_estimate=1).
     * After 19:00: stops fetching estimates, actual NAV fetch handled by fetchActualNavScheduler.
     */
    @Scheduled(fixedRate = 30000)
    public void refreshDailyNavRanking() {
        refreshDailyNavRanking(false);
    }

    /**
     * Real-time daily NAV update with optional startup mode.
     * @param isStartup If true, skip time window check (for startup auto-refresh)
     */
    public void refreshDailyNavRanking(boolean isStartup) {
        // 非交易日不更新
        if (!tradingDayUtil.isTradingDay(LocalDate.now())) {
            log.debug("非交易日，跳过估值更新");
            return;
        }

        LocalTime now = LocalTime.now();
        // 只在估值时间段内更新（9:25-19:00）
        if (!isStartup && !tradingDayUtil.isEstimateTimeWindow()) {
            return;
        }

        // 估值时间段，标记为估值数据
        boolean isEstimate = true;

        // Use AtomicBoolean.compareAndSet to prevent TOCTOU race condition
        if (!isUpdatingDailyNav.compareAndSet(false, true)) {
            log.debug("Daily NAV update already in progress, skipping");
            return;
        }
        LocalDate today = LocalDate.now();
        AtomicInteger updated = new AtomicInteger(0);
        AtomicInteger inserted = new AtomicInteger(0);

        try {
            // Fetch gainers and losers from East Money (5 pages each for 5s interval)
            List<Map<String, String>> allFunds = new java.util.ArrayList<>();
            for (int page = 1; page <= 10; page++) {
                try {
                    List<Map<String, String>> pageData = fetchHotFundsPage("zzf", "desc", "all", 100, page);
                    allFunds.addAll(pageData);
                    if (pageData.size() < 100) break;
                } catch (Exception e) {
                    log.debug("Failed to fetch gainers page {}: {}", page, e.getMessage());
                    break;
                }
            }
            for (int page = 1; page <= 10; page++) {
                try {
                    List<Map<String, String>> pageData = fetchHotFundsPage("zzf", "asc", "all", 100, page);
                    allFunds.addAll(pageData);
                    if (pageData.size() < 100) break;
                } catch (Exception e) {
                    log.debug("Failed to fetch losers page {}: {}", page, e.getMessage());
                    break;
                }
            }

            // Deduplicate by fund code
            Map<String, Map<String, String>> uniqueFunds = new java.util.LinkedHashMap<>();
            for (Map<String, String> fund : allFunds) {
                String code = fund.get("fundCode");
                if (code != null && !code.isEmpty()) {
                    uniqueFunds.putIfAbsent(code, fund);
                }
            }

            // Sort by daily return descending to ensure correct ordering
            List<Map<String, String>> sortedFunds = uniqueFunds.values().stream()
                    .filter(f -> {
                        String dr = f.get("dailyReturn");
                        return dr != null && !dr.isBlank() && !dr.equals("---");
                    })
                    .sorted((a, b) -> {
                        try {
                            BigDecimal da = new BigDecimal(a.get("dailyReturn").replace("%", "").trim());
                            BigDecimal db = new BigDecimal(b.get("dailyReturn").replace("%", "").trim());
                            return db.compareTo(da);
                        } catch (Exception e) {
                            return 0;
                        }
                    })
                    .collect(Collectors.toList());

            log.info("Fetched {} unique funds with daily return, sorted by return desc", sortedFunds.size());

            // Get all funds that already have today's data（含 is_estimate 状态）
            Map<String, Integer> existingFunds = new java.util.HashMap<>();
            List<FundNavEntity> todayRecords = fundNavMapper.selectList(
                    new QueryWrapper<FundNavEntity>()
                            .eq("nav_date", today)
                            .select("fund_code", "is_estimate"));
            for (FundNavEntity record : todayRecords) {
                existingFunds.put(record.getFundCode(), record.getIsEstimate());
            }

            // QDII/海外基金：由 refreshQDIIFunds 专用调度器更新（使用腾讯API，净值日期准确）
            // 这里跳过排行榜API写入的估值数据，避免用 today 作为 nav_date 覆盖实际日期
            Set<String> qdiiFundCodes = fundInfoMapper.selectList(buildQdiiFundWrapper(true)).stream()
                    .map(FundInfoEntity::getFundCode)
                    .collect(Collectors.toSet());

            // ========== 批量获取基金的实际净值日期（用于校正排行榜API的日期） ==========
            // 问题：排行榜API（fund.eastmoney.com/data/rankhandler.aspx）返回的数据
            // 可能把昨天的涨幅标记为今天的日期（如6月17日的涨幅标记为6月18日）
            // 解决：用东方财富移动端批量API（fundmobapi.eastmoney.com）的实际净值日期校正
            // 批量API返回的PDATE字段是基金公司公布的准确净值日期
            Map<String, LocalDate> batchNavDateMap = new java.util.HashMap<>();
            List<String> allFundCodes = sortedFunds.stream()
                    .map(f -> f.get("fundCode"))
                    .filter(c -> c != null && !qdiiFundCodes.contains(c))
                    .toList();
            int batchCheckSize = 50; // 批量API每批最多50只
            for (int i = 0; i < allFundCodes.size(); i += batchCheckSize) {
                List<String> batchCodes = allFundCodes.subList(i, Math.min(i + batchCheckSize, allFundCodes.size()));
                try {
                    Map<String, Map<String, String>> batchData = fetchBatchNavData(batchCodes);
                    for (Map.Entry<String, Map<String, String>> entry : batchData.entrySet()) {
                        String navDateStr = entry.getValue().get("navDate");
                        if (navDateStr != null && !navDateStr.isEmpty()) {
                            try {
                                batchNavDateMap.put(entry.getKey(), LocalDate.parse(navDateStr));
                            } catch (Exception ignored) {}
                        }
                    }
                } catch (Exception e) {
                    log.debug("批量获取净值日期失败: {}", e.getMessage());
                }
            }

            for (Map<String, String> fund : sortedFunds) {
                String fundCode = fund.get("fundCode");
                String dailyReturnStr = fund.get("dailyReturn");
                if (fundCode == null || dailyReturnStr == null || dailyReturnStr.isBlank()
                        || dailyReturnStr.equals("---")) {
                    continue;
                }

                // QDII/海外基金：跳过不存为今天的估值
                // 这些基金的净值日期滞后于A股（美股时差），由 refreshQDIIFunds 专用调度器更新
                if (qdiiFundCodes.contains(fundCode)) {
                    continue;
                }

                // 使用排行榜API返回的净值日期
                LocalDate navDate = today;
                String apiNavDate = fund.get("navDate");
                if (apiNavDate != null && !apiNavDate.isEmpty()) {
                    try {
                        navDate = LocalDate.parse(apiNavDate);
                    } catch (Exception e) {
                        // 解析失败，使用今天
                    }
                }

                // 用批量API的日期校正：如果批量API的日期更早，说明排行榜API返回了错误的日期
                // 例如：排行榜API返回6月18日，但批量API返回6月17日，说明数据实际是6月17日的
                LocalDate batchDate = batchNavDateMap.get(fundCode);
                if (batchDate != null && batchDate.isBefore(navDate)) {
                    navDate = batchDate;
                }

                boolean isActual = navDate.equals(today);

                // 已有实际涨幅数据，检查是否需要校正日期
                // 处理之前错误存储的数据（如6月17日的数据被存为6月18日）
                if (existingFunds.containsKey(fundCode) && existingFunds.get(fundCode) == 0) {
                    if (batchDate != null && batchDate.isBefore(today)) {
                        // 批量API的日期更早，需要校正已存储的数据
                        FundNavEntity todayRecord = fundNavMapper.selectOne(
                                new QueryWrapper<FundNavEntity>()
                                        .eq("fund_code", fundCode)
                                        .eq("nav_date", today)
                                        .last("LIMIT 1"));
                        if (todayRecord != null) {
                            // 检查正确日期是否已有记录
                            FundNavEntity correctDateRecord = fundNavMapper.selectOne(
                                    new QueryWrapper<FundNavEntity>()
                                            .eq("fund_code", fundCode)
                                            .eq("nav_date", batchDate)
                                            .last("LIMIT 1"));
                            if (correctDateRecord == null) {
                                // 正确日期无记录，移动到正确日期
                                todayRecord.setNavDate(batchDate);
                                fundNavMapper.updateById(todayRecord);
                            } else {
                                // 正确日期已有记录，删除今天的错误记录
                                fundNavMapper.deleteById(todayRecord.getId());
                            }
                        }
                    }
                    continue;
                }

                // 已有估值数据，但 API 现在返回实际涨幅，更新
                if (existingFunds.containsKey(fundCode) && existingFunds.get(fundCode) == 1 && isActual) {
                    try {
                        BigDecimal dailyReturn = new BigDecimal(dailyReturnStr.replace("%", "").trim());
                        FundNavEntity updateEntity = new FundNavEntity();
                        updateEntity.setIsEstimate(0);
                        updateEntity.setDailyReturn(dailyReturn);
                        fundNavMapper.update(updateEntity, new QueryWrapper<FundNavEntity>()
                                .eq("fund_code", fundCode)
                                .eq("nav_date", today));
                        updated.incrementAndGet();
                    } catch (Exception e) {
                        log.debug("Failed to update actual NAV for {}: {}", fundCode, e.getMessage());
                    }
                    continue;
                }

                // 已有实际涨幅数据，跳过（上面已处理估值→实际的更新）
                if (existingFunds.containsKey(fundCode)) {
                    continue;
                }

                try {
                    BigDecimal dailyReturn = new BigDecimal(dailyReturnStr.replace("%", "").trim());

                    FundNavEntity entity = new FundNavEntity();
                    entity.setFundCode(fundCode);
                    entity.setNavDate(navDate);
                    // 排行榜 API 不返回 unitNav，设为 null 让后续 fetchActualNavAfterClose 填充正确值
                    // 之前用 prevNav.getUnitNav() 会导致错误值传播（如货币基金 NAV 异常）
                    entity.setUnitNav(null);
                    entity.setDailyReturn(dailyReturn);
                    // 估值时间段（9:25-19:00）内排行榜 API 抓取的一律标记为当日估值数据（is_estimate=1）
                    entity.setIsEstimate(isEstimate ? 1 : 0);
                    fundNavMapper.insert(entity);
                    inserted.incrementAndGet();

                    // Auto-create fund_info if not exists
                    ensureFundInfoExists(fundCode, fund.get("fundName"), fund.get("fundType"));
                } catch (NumberFormatException e) {
                    log.debug("Invalid daily return value for {}: {}", fundCode, dailyReturnStr);
                } catch (Exception e) {
                    log.debug("Failed to update daily NAV for {}: {}", fundCode, e.getMessage());
                }
            }

            lastDailyNavUpdate = LocalDateTime.now();
            log.info("Daily NAV ranking update done. Updated: {}, Inserted: {}, Total fetched: {}",
                    updated.get(), inserted.get(), sortedFunds.size());

            // Notify frontend about data update
            if (updated.get() > 0 || inserted.get() > 0) {
                dataUpdateWebSocketHandler.notifyFundListUpdate();
                log.info("Notified frontend about fund list update");
            }
        } catch (Exception e) {
            log.error("Daily NAV ranking update failed", e);
        } finally {
            isUpdatingDailyNav.set(false);
        }
    }

    /**
     * 实际涨幅抓取调度器：每30秒执行一次
     * 交易日 9:25-22:00 期间检查是否有基金发布了实际涨幅，有则更新
     */
    @Scheduled(fixedRate = 30000)
    public void fetchActualNavScheduler() {
        // 非交易日不抓取
        if (!tradingDayUtil.isTradingDay(LocalDate.now())) {
            return;
        }

        // 交易日 9:25-22:00 期间都检查
        if (!tradingDayUtil.isEstimateTimeWindow() && !tradingDayUtil.isActualNavTimeWindow()) {
            return;
        }

        log.debug("开始检查实际涨幅数据...");
        fetchActualNavAfterClose();
    }

    /**
     * Post-close: fetch actual NAV from East Money and overwrite estimates.
     * For funds that had estimate data today, fetch the actual NAV and replace it.
     * 由 fetchActualNavScheduler 每30秒调用一次
     */
    // 防止调度器重叠运行
    private final java.util.concurrent.atomic.AtomicBoolean actualNavFetching = new java.util.concurrent.atomic.AtomicBoolean(false);

    /** 实际涨幅检查的轮转索引，用于分批检查基金 */
    private final AtomicInteger actualNavCheckOffset = new AtomicInteger(0);
    /** 每轮检查的基金数量 */
    private static final int ACTUAL_NAV_BATCH_SIZE = 3000;

    public void fetchActualNavAfterClose() {
        if (!actualNavFetching.compareAndSet(false, true)) {
            log.debug("Actual NAV fetch already running, skipping");
            return;
        }

        LocalDate today = LocalDate.now();

        try {
            // 获取所有活跃基金代码
            QueryWrapper<FundInfoEntity> fundWrapper = new QueryWrapper<>();
            fundWrapper.eq("status", 1).select("fund_code");
            List<FundInfoEntity> allFunds = fundInfoMapper.selectList(fundWrapper);

            if (allFunds.isEmpty()) {
                actualNavFetching.set(false);
                return;
            }

            List<String> allCodes = allFunds.stream()
                    .map(FundInfoEntity::getFundCode)
                    .toList();

            log.debug("批量获取实际涨幅: {} 只基金", allCodes.size());

            // 使用东方财富批量API获取实际净值（比逐只请求快60倍）
            AtomicInteger updated = new AtomicInteger(0);
            Map<String, LocalDate> batchNavDateMap = new java.util.HashMap<>();
            int batchSize = 50; // 批量API每批最多50只
            for (int i = 0; i < allCodes.size(); i += batchSize) {
                List<String> batchCodes = allCodes.subList(i, Math.min(i + batchSize, allCodes.size()));
                try {
                    Map<String, Map<String, String>> batchData = fetchBatchNavData(batchCodes);
                    for (Map.Entry<String, Map<String, String>> entry : batchData.entrySet()) {
                        String fundCode = entry.getKey();
                        Map<String, String> data = entry.getValue();
                        String navDate = data.get("navDate");
                        String dailyReturnStr = data.get("dailyReturn");
                        String navStr = data.get("nav");
                        String cumNavStr = data.get("cumNav");

                        if (navDate == null || dailyReturnStr == null || dailyReturnStr.isEmpty()
                                || dailyReturnStr.equals("-") || dailyReturnStr.equals("--")) continue;

                        LocalDate navLocalDate;
                        try {
                            navLocalDate = LocalDate.parse(navDate);
                        } catch (Exception e) {
                            continue;
                        }

                        // 记录批量API的净值日期（用于校正错误日期）
                        batchNavDateMap.put(fundCode, navLocalDate);

                        BigDecimal dailyReturn;
                        try {
                            dailyReturn = new BigDecimal(dailyReturnStr);
                        } catch (NumberFormatException e) {
                            continue;
                        }
                        BigDecimal nav = navStr != null ? new BigDecimal(navStr) : null;
                        BigDecimal cumNav = cumNavStr != null ? new BigDecimal(cumNavStr) : null;

                        // 查找该日期是否已有记录
                        FundNavEntity existing = fundNavMapper.selectOne(
                                new QueryWrapper<FundNavEntity>()
                                        .eq("fund_code", fundCode)
                                        .eq("nav_date", navLocalDate)
                                        .last("LIMIT 1"));

                        if (existing != null && existing.getIsEstimate() == 0) {
                            continue; // 已有实际涨幅，跳过
                        }

                        if (existing != null) {
                            existing.setDailyReturn(dailyReturn);
                            existing.setIsEstimate(0);
                            if (nav != null) existing.setUnitNav(nav);
                            if (cumNav != null) existing.setCumNav(cumNav);
                            fundNavMapper.updateById(existing);
                        } else {
                            FundNavEntity entity = new FundNavEntity();
                            entity.setFundCode(fundCode);
                            entity.setNavDate(navLocalDate);
                            entity.setDailyReturn(dailyReturn);
                            entity.setIsEstimate(0);
                            if (nav != null) entity.setUnitNav(nav);
                            if (cumNav != null) entity.setCumNav(cumNav);
                            fundNavMapper.insert(entity);
                        }
                        updated.incrementAndGet();
                    }
                } catch (Exception e) {
                    log.debug("批量获取实际涨幅失败 (batch {}): {}", i / batchSize, e.getMessage());
                }
            }

            if (updated.get() > 0) {
                log.info("批量获取实际涨幅完成: 更新 {} 只基金", updated.get());
                // 清除排行榜缓存（数据已更新）
                redisCacheService.deleteByPrefix("ranking:");
                redisCacheService.deleteByPrefix("funds:suggestions");
            }

            // ========== 校正错误日期的数据 ==========
            // 问题：排行榜API（refreshDailyNavRanking）可能把昨天的数据标记为今天
            // 例如：6月17日的涨幅被存为6月18日（因为排行榜API返回的日期是6月18日）
            // 解决：对比批量API的实际净值日期，如果更早则移动到正确日期
            log.debug("batchNavDateMap 大小: {}", batchNavDateMap.size());
            QueryWrapper<FundNavEntity> todayDataQuery = new QueryWrapper<>();
            todayDataQuery.eq("nav_date", today).eq("is_estimate", 0).isNotNull("daily_return");
            List<FundNavEntity> todayDataList = fundNavMapper.selectList(todayDataQuery);
            log.debug("今日实际数据数量: {}", todayDataList.size());
            int corrected = 0;
            for (FundNavEntity todayRecord : todayDataList) {
                LocalDate batchDate = batchNavDateMap.get(todayRecord.getFundCode());
                if (batchDate != null && batchDate.isBefore(today)) {
                    // 批量API的日期更早，说明数据被错误地标记为今天
                    log.debug("校正 {} 日期从 {} 到 {}", todayRecord.getFundCode(), today, batchDate);
                    FundNavEntity correctDateRecord = fundNavMapper.selectOne(
                            new QueryWrapper<FundNavEntity>()
                                    .eq("fund_code", todayRecord.getFundCode())
                                    .eq("nav_date", batchDate)
                                    .last("LIMIT 1"));
                    if (correctDateRecord == null) {
                        // 正确日期无记录，移动到正确日期
                        todayRecord.setNavDate(batchDate);
                        fundNavMapper.updateById(todayRecord);
                        corrected++;
                    } else {
                        // 正确日期已有记录，删除今天的错误记录
                        fundNavMapper.deleteById(todayRecord.getId());
                        corrected++;
                    }
                }
            }
            if (corrected > 0) {
                log.info("校正错误日期数据: {} 只基金", corrected);
            }

            // 更新自选基金的账户资产（复利计算）
            try {
                int assetUpdated = watchlistService.updateWatchlistAssetsAfterClose(today);
                if (assetUpdated > 0) {
                    log.info("自选基金资产更新完成，更新 {} 条", assetUpdated);
                }
            } catch (Exception e) {
                log.warn("更新自选基金资产失败: {}", e.getMessage());
            }
        } catch (Exception e) {
            log.error("批量获取实际涨幅失败", e);
        } finally {
            actualNavFetching.set(false);
        }
    }

    /**
     * 批量获取基金净值数据（东方财富移动端API）
     *
     * <p>一次请求可获取50只基金数据，比逐只请求快60倍。</p>
     * <p>返回格式：Map<基金代码, Map<navDate, dailyReturn, nav, cumNav>></p>
     *
     * @param fundCodes 基金代码列表（最多50只）
     * @return 基金净值数据
     */
    private Map<String, Map<String, String>> fetchBatchNavData(List<String> fundCodes) {
        Map<String, Map<String, String>> result = new java.util.HashMap<>();
        if (fundCodes == null || fundCodes.isEmpty()) return result;

        try {
            String codes = String.join(",", fundCodes);
            String url = "https://fundmobapi.eastmoney.com/FundMNewApi/FundMNFInfo"
                    + "?pageIndex=1&pageSize=" + fundCodes.size()
                    + "&plat=Android&appType=ttjj&product=EFund&Version=1"
                    + "&deviceid=1&Ession=1&Fcodes=" + codes;

            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(url))
                    .header("User-Agent", "okhttp/3.12.1")
                    .timeout(java.time.Duration.ofSeconds(10))
                    .GET()
                    .build();

            java.net.http.HttpResponse<String> response = HTTP_CLIENT.send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
            String body = response.body();

            com.fasterxml.jackson.databind.JsonNode root = objectMapper.readTree(body);
            com.fasterxml.jackson.databind.JsonNode datas = root.get("Datas");
            if (datas == null || !datas.isArray()) return result;

            for (com.fasterxml.jackson.databind.JsonNode item : datas) {
                if (item == null || item.isNull()) continue;
                String fundCode = item.has("FCODE") ? item.get("FCODE").asText() : null;
                if (fundCode == null) continue;

                Map<String, String> data = new java.util.HashMap<>();
                data.put("navDate", item.has("PDATE") ? item.get("PDATE").asText() : null);
                data.put("dailyReturn", item.has("NAVCHGRT") ? item.get("NAVCHGRT").asText() : null);
                data.put("nav", item.has("NAV") ? item.get("NAV").asText() : null);
                data.put("cumNav", item.has("ACCNAV") ? item.get("ACCNAV").asText() : null);
                result.put(fundCode, data);
            }
        } catch (Exception e) {
            log.debug("批量获取基金净值失败: {}", e.getMessage());
        }

        return result;
    }

    /**
     * 批量获取基金净值数据（公开方法，供 WatchlistController 和 FundDataService 调用）
     *
     * <p>一次请求可获取50只基金数据，自动分批处理。</p>
     * <p>返回格式：Map<基金代码, Map<navDate, dailyReturn, nav, cumNav>></p>
     *
     * @param fundCodes 基金代码列表
     * @return 基金净值数据
     */
    public Map<String, Map<String, String>> fetchBatchNavDataForCodes(List<String> fundCodes) {
        Map<String, Map<String, String>> result = new java.util.HashMap<>();
        if (fundCodes == null || fundCodes.isEmpty()) return result;

        // 分批处理（每批最多50只）
        int batchSize = 50;
        for (int i = 0; i < fundCodes.size(); i += batchSize) {
            List<String> batch = fundCodes.subList(i, Math.min(i + batchSize, fundCodes.size()));
            try {
                Map<String, Map<String, String>> batchResult = fetchBatchNavData(batch);
                result.putAll(batchResult);
            } catch (Exception e) {
                log.debug("批量获取基金净值失败 (batch {}): {}", i / batchSize, e.getMessage());
            }
        }

        return result;
    }

    /**
     * 批量获取基金历史净值数据（用于填充缺失的周期收益计算数据）
     *
     * <p>从东方财富历史净值API获取指定日期的NAV数据，用于计算1月/1年等周期收益。</p>
     * <p>只获取缺失的日期数据，避免重复请求。</p>
     *
     * @param fundCodes 基金代码列表
     * @param targetDates 目标日期列表（如30天前、365天前）
     * @return 更新的记录数
     */
    public int fetchHistoricalNavForPeriodReturns(List<String> fundCodes, List<LocalDate> targetDates) {
        if (fundCodes == null || fundCodes.isEmpty() || targetDates == null || targetDates.isEmpty()) {
            return 0;
        }

        int totalUpdated = 0;
        for (LocalDate targetDate : targetDates) {
            // 检查哪些基金缺少该日期的NAV数据
            List<String> missingCodes = new java.util.ArrayList<>();
            for (String code : fundCodes) {
                FundNavEntity existing = fundNavMapper.selectOne(
                        new QueryWrapper<FundNavEntity>()
                                .eq("fund_code", code)
                                .eq("nav_date", targetDate)
                                .last("LIMIT 1"));
                if (existing == null || existing.getUnitNav() == null || existing.getUnitNav().compareTo(java.math.BigDecimal.ZERO) <= 0) {
                    missingCodes.add(code);
                }
            }

            if (missingCodes.isEmpty()) continue;

            log.info("获取 {} 只基金在 {} 的历史NAV数据", missingCodes.size(), targetDate);

            // 使用历史净值API获取指定日期的数据
            int updated = 0;
            for (String code : missingCodes) {
                try {
                    // 使用历史净值API获取指定日期附近的数据
                    List<FundNav> historyNavs = eastMoneyAdapter.fetchNavHistory(code, targetDate.minusDays(5));
                    for (FundNav nav : historyNavs) {
                        if (nav.navDate() != null && nav.unitNav() != null) {
                            // 检查返回的日期是否在目标日期附近（±3天）
                            long daysDiff = java.time.temporal.ChronoUnit.DAYS.between(nav.navDate(), targetDate);
                            if (Math.abs(daysDiff) <= 3) {
                                // 更新或插入NAV数据
                                FundNavEntity existing = fundNavMapper.selectOne(
                                        new QueryWrapper<FundNavEntity>()
                                                .eq("fund_code", code)
                                                .eq("nav_date", nav.navDate())
                                                .last("LIMIT 1"));
                                if (existing != null) {
                                    if (existing.getUnitNav() == null || existing.getUnitNav().compareTo(java.math.BigDecimal.ZERO) <= 0) {
                                        existing.setUnitNav(nav.unitNav());
                                        fundNavMapper.updateById(existing);
                                        updated++;
                                    }
                                } else {
                                    FundNavEntity newNav = new FundNavEntity();
                                    newNav.setFundCode(code);
                                    newNav.setNavDate(nav.navDate());
                                    newNav.setUnitNav(nav.unitNav());
                                    newNav.setCumNav(nav.cumNav());
                                    newNav.setDailyReturn(nav.dailyReturn());
                                    newNav.setIsEstimate(0);
                                    fundNavMapper.insert(newNav);
                                    updated++;
                                }
                                break; // 找到目标日期附近的数据就停止
                            }
                        }
                    }
                } catch (Exception e) {
                    log.debug("获取基金 {} 历史NAV失败: {}", code, e.getMessage());
                }
                // 限制API调用频率，避免被封
                if (updated % 10 == 0 && updated > 0) {
                    try { Thread.sleep(100); } catch (InterruptedException ignored) {}
                }
            }
            totalUpdated += updated;
            log.info("更新 {} 只基金在 {} 的NAV数据", updated, targetDate);
        }

        return totalUpdated;
    }

    /**
     * Fetch actual NAV for a single fund and save/update in database.
     * 历史净值API返回今天日期即为基金公司公布的实际净值，直接采用。
     * QDII基金的净值日期可能滞后（美股时差），允许最近3天内的数据。
     * @return true if successful
     */
    private boolean fetchAndSaveActualNav(String fundCode, LocalDate today, FundNavEntity existing) {
        try {
            // 用历史净值API获取最新净值（来自基金公司公布的实际净值）
            FundNav latestNav = eastMoneyAdapter.fetchLatestNav(fundCode);

            if (latestNav == null || latestNav.navDate() == null) {
                return false;
            }

            // 历史净值API返回今天日期 = 基金公司已公布实际净值
            // QDII基金净值日期可能滞后（美股时差），不限制日期范围
            if (latestNav.dailyReturn() == null) {
                return false;
            }

            // 使用API返回的实际净值日期（QDII基金可能是昨天或更早的日期）
            LocalDate navDate = latestNav.navDate();

            // 检查该日期是否已有实际涨幅数据
            FundNavEntity existingByDate = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", fundCode)
                            .eq("nav_date", navDate)
                            .last("LIMIT 1"));
            if (existingByDate != null && existingByDate.getIsEstimate() == 0
                    && existingByDate.getDailyReturn() != null) {
                return false; // 该日期已有实际涨幅，跳过
            }

            if (existingByDate != null) {
                // 更新已有记录（可能是错误的估值数据）
                existingByDate.setUnitNav(latestNav.unitNav());
                existingByDate.setCumNav(latestNav.cumNav());
                existingByDate.setDailyReturn(latestNav.dailyReturn());
                existingByDate.setIsEstimate(0);
                fundNavMapper.updateById(existingByDate);
            } else {
                FundNavEntity entity = new FundNavEntity();
                entity.setFundCode(fundCode);
                entity.setNavDate(navDate);
                entity.setUnitNav(latestNav.unitNav());
                entity.setCumNav(latestNav.cumNav());
                entity.setDailyReturn(latestNav.dailyReturn());
                entity.setIsEstimate(0);
                fundNavMapper.insert(entity);
            }
            return true;
        } catch (Exception e) {
            log.debug("Failed to fetch actual NAV for {}: {}", fundCode, e.getMessage());
            return false;
        }
    }

    /**
     * Pre-open transition: at 9:00 on weekdays, convert yesterday's actual data to today's estimates.
     * This clears yesterday's stale actual data so that refreshDailyNavRanking() can start fresh
     * with new estimate data for today.
     * Also handles the case where the app was offline during post-close — any remaining estimates
     * from yesterday are cleaned up.
     */
    @Scheduled(cron = "0 0 9 * * MON-FRI")
    public void preOpenTransition() {
        // 非交易日不执行
        if (!tradingDayUtil.isTradingDay(LocalDate.now())) {
            log.info("非交易日，跳过开盘前转换");
            return;
        }
        LocalDate today = LocalDate.now();
        LocalDate yesterday = today.minusDays(1);
        log.info("Starting pre-open transition for {}", today);

        try {
            // 1. Delete yesterday's estimate records that were never replaced by actual data
            QueryWrapper<FundNavEntity> oldEstimateWrapper = new QueryWrapper<>();
            oldEstimateWrapper.eq("nav_date", yesterday).eq("is_estimate", 1);
            int deleted = fundNavMapper.delete(oldEstimateWrapper);
            if (deleted > 0) {
                log.info("Cleaned up {} stale estimate records from {}", deleted, yesterday);
            }

            // 2. Clear today's estimate records (in case of restart/re-run)
            // refreshDailyNavRanking will repopulate them during trading hours
            QueryWrapper<FundNavEntity> todayEstimateWrapper = new QueryWrapper<>();
            todayEstimateWrapper.eq("nav_date", today).eq("is_estimate", 1);
            int todayDeleted = fundNavMapper.delete(todayEstimateWrapper);
            if (todayDeleted > 0) {
                log.info("Cleared {} existing estimate records for today", todayDeleted);
            }

            log.info("Pre-open transition completed");
        } catch (Exception e) {
            log.error("Pre-open transition failed", e);
        }
    }

    /**
     * 每日定投任务
     *
     * <p>在交易日 10:00 执行，检查所有开启定投的自选基金并执行定投。</p>
     * <p>定投规则：</p>
     * <ul>
     *   <li>每天频率：每个交易日执行</li>
     *   <li>每周频率：仅在指定星期几的交易日执行</li>
     *   <li>使用当天最新净值计算</li>
     * </ul>
     */
    @Scheduled(cron = "0 0 10 * * MON-FRI")
    public void executeAutoInvest() {
        LocalDate today = LocalDate.now();

        // 非交易日不执行
        if (!tradingDayUtil.isTradingDay(today)) {
            return;
        }

        try {
            int count = watchlistService.executeDailyAutoInvest(today);
            if (count > 0) {
                log.info("每日定投任务执行完成，共执行 {} 笔", count);
            }
        } catch (Exception e) {
            log.error("每日定投任务执行失败", e);
        }
    }

    /**
     * 每日买入确认任务
     *
     * <p>在每个交易日上午 9:30 执行，检查所有待确认的买入记录，
     * 如果当前日期 >= 确认日期，则自动确认，资金计入账户资产。</p>
     *
     * <p>确认规则：</p>
     * <ul>
     *   <li>交易日下午3点前买入：下一个交易日确认</li>
     *   <li>交易日下午3点后买入：下下一个交易日确认</li>
     *   <li>非交易日买入：顺延到下一个交易日开始计算</li>
     * </ul>
     */
    @Scheduled(cron = "0 30 9 * * MON-FRI")
    public void executePurchaseConfirmation() {
        LocalDate today = LocalDate.now();

        // 非交易日不执行
        if (!tradingDayUtil.isTradingDay(today)) {
            return;
        }

        try {
            int count = purchaseConfirmationService.executeDailyConfirmation();
            if (count > 0) {
                log.info("每日买入确认任务执行完成，共确认 {} 笔", count);
            }
        } catch (Exception e) {
            log.error("每日买入确认任务执行失败", e);
        }
    }

    private void ensureFundInfoExists(String fundCode, String fundName, String fundTypeStr) {
        FundInfoEntity existing = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>().eq("fund_code", fundCode));
        if (existing == null && fundName != null) {
            FundInfoEntity entity = new FundInfoEntity();
            entity.setFundCode(fundCode);
            entity.setFundName(fundName);
            try {
                entity.setFundType(Integer.parseInt(fundTypeStr));
            } catch (Exception e) {
                entity.setFundType(0);
            }
            entity.setStatus(1);
            fundInfoMapper.insert(entity);
        }
    }

    public boolean isUpdatingDailyNav() {
        return isUpdatingDailyNav.get();
    }

    public LocalDateTime getLastDailyNavUpdate() {
        return lastDailyNavUpdate;
    }

    /**
     * Fetch hot funds from East Money with pagination support.
     */
    private List<Map<String, String>> fetchHotFundsPage(String sortField, String sortType, String fundType, int pageSize, int page) {
        List<Map<String, String>> result = new java.util.ArrayList<>();
        try {
            String url = String.format(
                    "http://fund.eastmoney.com/data/rankhandler.aspx?op=ph&dt=kf&ft=%s&rs=&gs=0&sc=%s&st=%s&pi=%d&pn=%d",
                    fundType, sortField, sortType, page, pageSize);

            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "http://fund.eastmoney.com/data/fundranking.html")
                    .GET()
                    .build();

            java.net.http.HttpResponse<String> response = HTTP_CLIENT.send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
            String body = response.body();

            java.util.regex.Pattern dataPattern = java.util.regex.Pattern.compile("datas:\\[(.*?)\\]", java.util.regex.Pattern.DOTALL);
            java.util.regex.Matcher dataMatcher = dataPattern.matcher(body);

            if (dataMatcher.find()) {
                String datasStr = dataMatcher.group(1);
                java.util.regex.Pattern itemPattern = java.util.regex.Pattern.compile("\"([^\"]+)\"");
                java.util.regex.Matcher itemMatcher = itemPattern.matcher(datasStr);

                while (itemMatcher.find()) {
                    String row = itemMatcher.group(1);
                    String[] fields = row.split(",");
                    // 东方财富排行榜 API 字段顺序:
                    // [0]=基金代码, [1]=基金名称, [2]=基金类型代码, [3]=净值日期, [4]=单位净值, [5]=累计净值, [6]=日增长率
                    if (fields.length >= 7) {
                        Map<String, String> fund = new java.util.LinkedHashMap<>();
                        fund.put("fundCode", fields[0]);
                        fund.put("fundName", fields[1]);
                        // fields[2] 是基金类型代码（gp/hh/zq/hb/qdii），不是日期
                        fund.put("fundType", fields[2]);
                        // fields[3] 是净值日期（格式如 "2026-06-18"）
                        if (fields[3].matches("\\d{4}-\\d{2}-\\d{2}")) {
                            fund.put("navDate", fields[3]);
                        }
                        // fields[6] 是日增长率（百分比）
                        fund.put("dailyReturn", fields[6]);
                        result.add(fund);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Failed to fetch hot funds page {}: {}", page, e.getMessage());
        }
        return result;
    }

    /**
     * Get cached estimate for a fund. Returns null if not cached.
     */
    public Map<String, String> getCachedEstimate(String fundCode) {
        return estimateCache.get(fundCode);
    }

    /**
     * Get all cached estimates.
     */
    public Map<String, Map<String, String>> getAllCachedEstimates() {
        return new ConcurrentHashMap<>(estimateCache);
    }

    /**
     * Manually put an estimate into cache (called when user fetches individually).
     */
    public void cacheEstimate(String fundCode, Map<String, String> estimate) {
        estimateCache.put(fundCode, estimate);
    }

    /**
     * 后台定时刷新大盘指数数据（每5秒）
     * 交易时段自动刷新（每5秒真实抓取一次），非交易时段不刷新
     * 刷新后通过 WebSocket 推送前端，同时清除 Redis 缓存
     */
    @Scheduled(fixedRate = 5000)
    public void refreshMarketIndices() {
        // 仅在A股盘中交易时段（9:30-11:30, 13:00-15:00）高频刷新，
        // 午休/收盘后数据不变，避免无意义请求
        if (tradingDayUtil.getAShareSession() != TradingDayUtil.AShareSession.TRADING) {
            return;
        }
        try {
            List<Map<String, String>> indices = eastMoneyAdapter.fetchMarketIndices();
            // 抓取到有效数据才清除缓存并推送；失败时保留旧缓存，避免前端短时空数据
            if (indices == null || indices.isEmpty()) {
                log.debug("大盘指数本次抓取为空，保留旧缓存");
                return;
            }
            // 清除大盘指数 Redis 缓存，下一次前端请求读到 adapter 最新数据
            redisCacheService.delete("market:indices:v2");
            // 推送 WebSocket 通知，前端收到后立即刷新，实现每5秒实时更新
            dataUpdateWebSocketHandler.notifyMarketIndexUpdate();
            log.debug("大盘指数数据已刷新（{} 条）", indices.size());
        } catch (Exception e) {
            log.debug("刷新大盘指数失败: {}", e.getMessage());
        }
    }

    /**
     * 专门更新QDII基金净值（每10秒）
     * 使用腾讯基金API批量获取，一次50只，356只QDII基金约7秒遍历一轮
     * 比逐只调用东方财富历史净值API快得多
     */
    @Scheduled(fixedRate = 60000)
    public void refreshQDIIFunds() {
        if (!tradingDayUtil.isTradingDay(LocalDate.now())) {
            return;
        }

        try {
            LocalDate today = LocalDate.now();

            // 获取所有QDII/海外基金代码（类型=7 或 名称含QDII/海外关键词，关键词来自外部配置）
            QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
            wrapper.eq("status", 1)
                    .and(w -> {
                        w.eq("fund_type", 7);
                        for (String keyword : fundAnalysisProperties.getRanking().getQdiiFundNameKeywords()) {
                            w.or().like("fund_name", keyword);
                        }
                    })
                    .select("fund_code");
            List<FundInfoEntity> qdiiFunds = fundInfoMapper.selectList(wrapper);
            if (qdiiFunds.isEmpty()) return;

            List<String> codes = qdiiFunds.stream()
                    .map(FundInfoEntity::getFundCode)
                    .toList();

            // 分批获取（腾讯API每批最多50只）
            int batchSize = 50;
            AtomicInteger updated = new AtomicInteger(0);
            for (int i = 0; i < codes.size(); i += batchSize) {
                List<String> batch = codes.subList(i, Math.min(i + batchSize, codes.size()));
                Map<String, Map<String, String>> navData = eastMoneyAdapter.fetchQDIIFundNav(batch);

                for (Map.Entry<String, Map<String, String>> entry : navData.entrySet()) {
                    String fundCode = entry.getKey();
                    String navDate = entry.getValue().get("navDate");
                    String dailyReturnStr = entry.getValue().get("dailyReturn");

                    if (navDate == null || navDate.isEmpty()) continue;
                    if (dailyReturnStr == null || dailyReturnStr.isEmpty()) continue;

                    // QDII基金净值日期可能滞后（美股周末不开盘），允许最近3天内的数据
                    LocalDate navLocalDate = LocalDate.parse(navDate);
                    long daysBetween = java.time.temporal.ChronoUnit.DAYS.between(navLocalDate, today);
                    if (daysBetween < 0 || daysBetween > 3) continue;

                    // 已经用这个日期的数据更新过了，跳过
                    FundNavEntity existingByDate = fundNavMapper.selectOne(
                            new QueryWrapper<FundNavEntity>()
                                    .eq("fund_code", fundCode)
                                    .eq("nav_date", navLocalDate)
                                    .last("LIMIT 1"));
                    if (existingByDate != null && existingByDate.getIsEstimate() == 0
                            && existingByDate.getDailyReturn() != null) {
                        log.debug("QDII基金 {} 已有实际涨幅 ({}), 跳过", fundCode, navDate);
                        continue;
                    }

                    try {
                        BigDecimal dailyReturn = new BigDecimal(dailyReturnStr);

                        // 查找该净值日期的记录（QDII基金用实际净值日期，不是今天）
                        FundNavEntity existing = fundNavMapper.selectOne(
                                new QueryWrapper<FundNavEntity>()
                                        .eq("fund_code", fundCode)
                                        .eq("nav_date", navLocalDate)
                                        .last("LIMIT 1"));

                        if (existing != null && existing.getIsEstimate() == 0) {
                            continue; // 已有实际涨幅
                        }

                        if (existing != null) {
                            existing.setDailyReturn(dailyReturn);
                            existing.setIsEstimate(0);
                            fundNavMapper.updateById(existing);
                            log.debug("QDII基金 {} 更新实际涨幅: {}% (日期:{})", fundCode, dailyReturn, navDate);
                        } else {
                            FundNavEntity entity = new FundNavEntity();
                            entity.setFundCode(fundCode);
                            entity.setNavDate(navLocalDate);
                            entity.setDailyReturn(dailyReturn);
                            entity.setIsEstimate(0);
                            fundNavMapper.insert(entity);
                            log.debug("QDII基金 {} 插入实际涨幅: {}% (日期:{})", fundCode, dailyReturn, navDate);
                        }
                        updated.incrementAndGet();
                    } catch (Exception e) {
                        log.debug("QDII基金 {} 更新失败: {}", fundCode, e.getMessage());
                    }
                }
            }

            if (updated.get() > 0) {
                log.info("QDII基金更新完成: {} 只 (共检查{}只)", updated.get(), codes.size());
            }

            // ========== 基于持仓自主计算QDII基金当日估值 ==========
            // 东方财富估值API对QDII基金计算不准确（可能使用过时持仓数据）
            // 改为自主计算：读取基金最新持仓 + 腾讯实时股票行情 → 加权平均涨幅
            //
            // 更新策略（按美股交易时段）：
            // - 盘前/盘中/盘后：更新所有QDII基金估值（实时跟踪美股涨跌）
            // - 休市期间：只更新没有今天估值的基金（补充缺失数据）
            LocalDate todayForEstimate = LocalDate.now();

            // 判断美股当前交易时段
            UsSession usSession = tradingDayUtil.getUsSession();
            boolean isUsActive = usSession == UsSession.NIGHT
                    || usSession == UsSession.PRE_MARKET
                    || usSession == UsSession.REGULAR
                    || usSession == UsSession.AFTER_HOURS;
            List<String> fundsToUpdate;
            if (isUsActive) {
                // 美股有交易活动（盘前/盘中/盘后）：更新所有QDII基金估值
                log.debug("美股{}时段，更新全部QDII基金估值", usSession.getLabel());
                fundsToUpdate = codes;
            } else {
                // 美股休市：只更新没有今天估值的基金（补充缺失数据）
                QueryWrapper<FundNavEntity> staleQuery = new QueryWrapper<>();
                staleQuery.in("fund_code", codes)
                        .eq("nav_date", todayForEstimate)
                        .eq("is_estimate", 1);
                Set<String> alreadyHasEstimate = fundNavMapper.selectList(staleQuery).stream()
                        .map(FundNavEntity::getFundCode)
                        .collect(Collectors.toSet());
                fundsToUpdate = new java.util.ArrayList<>();
                for (String fundCode : codes) {
                    if (alreadyHasEstimate.contains(fundCode)) continue;
                    // 检查是否有今天的估值，没有则需要更新
                    FundNavEntity latest = fundNavMapper.selectOne(
                            new QueryWrapper<FundNavEntity>()
                                    .eq("fund_code", fundCode)
                                    .orderByDesc("nav_date")
                                    .last("LIMIT 1"));
                    if (latest != null && latest.getNavDate() != null
                            && latest.getNavDate().isBefore(todayForEstimate)) {
                        fundsToUpdate.add(fundCode);
                    }
                }
            }

            if (!fundsToUpdate.isEmpty()) {
                AtomicInteger estimateUpdated = new AtomicInteger(0);
                // 并发计算每只基金的估值（基于持仓+实时行情，使用共享线程池）
                try {
                    List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
                    for (String fundCode : fundsToUpdate) {
                        futures.add(qdiiExecutor.submit(() -> {
                            try {
                                // 基于持仓自主计算估值
                                // 盘前/盘后/夜盘时段优先使用盘前报价数据（新浪财经等）
                                BigDecimal estimateReturn = null;
                                if (usSession == UsSession.PRE_MARKET || usSession == UsSession.AFTER_HOURS
                                        || usSession == UsSession.NIGHT) {
                                    try {
                                        Map<String, Object> preMarketResult = fundDataService.calculatePreMarketEstimateFromHoldings(fundCode);
                                        Object preMarketReturn = preMarketResult.get("estimateReturn");
                                        if (preMarketReturn instanceof BigDecimal bd && bd.compareTo(BigDecimal.ZERO) != 0) {
                                            estimateReturn = bd;
                                        }
                                    } catch (Exception e) {
                                        log.debug("QDII盘前估值失败 {}，回退到普通估值: {}", fundCode, e.getMessage());
                                    }
                                }
                                // 盘中或盘前估算失败时，使用普通估算
                                if (estimateReturn == null) {
                                    estimateReturn = fundDataService.calculateEstimateFromHoldings(fundCode);
                                }
                                if (estimateReturn == null) return;

                                FundNavEntity existingToday = fundNavMapper.selectOne(
                                        new QueryWrapper<FundNavEntity>()
                                                .eq("fund_code", fundCode)
                                                .eq("nav_date", todayForEstimate)
                                                .last("LIMIT 1"));
                                // 不覆盖已有的实际净值数据（is_estimate=0）
                                if (existingToday != null && existingToday.getIsEstimate() == 0) {
                                    log.debug("QDII基金 {} 已有实际净值，跳过估值更新", fundCode);
                                    return;
                                }
                                if (existingToday != null) {
                                    existingToday.setDailyReturn(estimateReturn);
                                    existingToday.setIsEstimate(1);
                                    fundNavMapper.updateById(existingToday);
                                } else {
                                    FundNavEntity entity = new FundNavEntity();
                                    entity.setFundCode(fundCode);
                                    entity.setNavDate(todayForEstimate);
                                    entity.setDailyReturn(estimateReturn);
                                    entity.setIsEstimate(1);
                                    fundNavMapper.insert(entity);
                                }
                                estimateUpdated.incrementAndGet();
                            } catch (Exception e) {
                                log.debug("QDII估值计算失败 {}: {}", fundCode, e.getMessage());
                            }
                        }));
                    }
                    for (java.util.concurrent.Future<?> f : futures) {
                        try { f.get(30, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception ignored) {}
                    }
                } catch (Exception e) {
                    log.warn("QDII估值计算异常: {}", e.getMessage());
                }
                if (estimateUpdated.get() > 0) {
                    log.info("QDII基金当日估值更新(持仓计算): {} 只 (共{}只)", estimateUpdated.get(), fundsToUpdate.size());
                }
            }
        } catch (Exception e) {
            log.debug("QDII基金更新失败: {}", e.getMessage());
        }
    }

    /**
     * 判断美股是否开盘（用于QDII基金估值更新策略）
     *
     * <p>美股交易时间：美国东部时间 9:30-16:00（周一至周五）</p>
     * <p>对应北京时间：21:30-04:00（夏令时）/ 22:30-05:00（冬令时）</p>
     * <p>周末及美国法定节假日不开盘</p>
     *
     * <p>用途：美股开盘期间，每10秒更新所有QDII基金估值（实时跟踪美股涨跌）；</p>
     * <p>美股收盘期间，只补充缺失的估值数据。</p>
     *
     * @return true 表示美股开盘中
     */
    private boolean isUsMarketOpenForQDII() {
        // 使用美东时间判断，自动处理夏令时/冬令时切换
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(java.time.ZoneId.of("America/New_York"));
        int hour = now.getHour();
        int minute = now.getMinute();
        int dayOfWeek = now.getDayOfWeek().getValue();
        // 周末不开盘
        if (dayOfWeek == 6 || dayOfWeek == 7) return false;
        // 交易时间：9:30-16:00 美东时间
        int timeNum = hour * 100 + minute;
        return timeNum >= 930 && timeNum <= 1600;
    }

    /**
     * 每天凌晨 1 点更新基金投资区域分类
     * <p>
     * 根据最新持仓数据，分析QDII基金的投资区域（美股/港股/欧洲等）。
     * 在午夜缓存清理之后运行，确保使用最新的持仓数据。
     */
    @Scheduled(cron = "0 0 1 * * *")
    public void refreshMarketRegion() {
        try {
            int updated = fundMarketRegionService.batchUpdateMarketRegion();
            if (updated > 0) {
                log.info("每日投资区域分类更新完成: {} 只基金", updated);
            }
        } catch (Exception e) {
            log.warn("每日投资区域分类更新失败: {}", e.getMessage());
        }
    }
}