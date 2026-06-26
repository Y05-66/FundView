package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.common.util.RedisCacheService;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.common.util.TradingDayUtil.UsSession;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import com.fundanalysis.domain.model.StockPreMarketQuote;

/**
 * 美股行情服务
 *
 * <p>提供美股市场交易时段判断、美股指数行情、美股基金估算涨幅等功能。</p>
 *
 * <p>美股交易时段（东部时间）：</p>
 * <ul>
 *   <li>盘前：4:00-9:30 ET</li>
 *   <li>盘中：9:30-16:00 ET</li>
 *   <li>盘后：16:00-20:00 ET</li>
 * </ul>
 *
 * @see TradingDayUtil 交易日工具类
 * @see FundDataService 基金数据服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class USMarketService {

    private final TradingDayUtil tradingDayUtil;
    private final FundDataSourcePort dataSource;
    private final FundDataService fundDataService;
    private final FundInfoMapper fundInfoMapper;
    private final FundNavMapper fundNavMapper;
    private final RedisCacheService redisCacheService;

    /** 美股指数 secid 前缀 */
    private static final Set<String> US_INDEX_SECIDS = Set.of("100.DJIA", "100.NDX", "100.SPX");

    /** 缓存键 */
    private static final String CACHE_KEY_FUNDS = "us:funds";
    private static final String CACHE_KEY_INDICES = "us:indices";

    /** 缓存 TTL：交易时段 30 秒，非交易时段 5 分钟 */
    private static final long TRADING_CACHE_TTL = 30;
    private static final long CLOSED_CACHE_TTL = 5;

    /**
     * 获取当前美股交易时段信息
     *
     * @return 包含 session（枚举值）和 sessionLabel（中文标签）的 Map
     */
    public Map<String, String> getCurrentSession() {
        UsSession session = tradingDayUtil.getUsSession();
        Map<String, String> result = new LinkedHashMap<>();
        result.put("session", session.name());
        result.put("sessionLabel", session.getLabel());
        return result;
    }

    /**
     * 获取美股三大指数行情（道琼斯、纳斯达克、标普500）
     *
     * <p>从全量市场指数中筛选美股指数，带 Redis 缓存。</p>
     *
     * @return 美股指数行情列表，每项包含 name、secid、price、changePct、changeAmt 等字段
     */
    public List<Map<String, String>> getUSIndices() {
        // 尝试读取缓存
        List<Map<String, String>> cached = redisCacheService.get(CACHE_KEY_INDICES, new TypeReference<>() {});
        if (cached != null) return cached;

        List<Map<String, String>> allIndices = dataSource.fetchMarketIndices();
        List<Map<String, String>> result = allIndices.stream()
                .filter(idx -> US_INDEX_SECIDS.contains(idx.getOrDefault("secid", "")))
                .collect(Collectors.toList());

        // 缓存：交易时段 30 秒，非交易时段 2.5 分钟
        redisCacheService.setWithTradingAware(CACHE_KEY_INDICES, result, TRADING_CACHE_TTL, TimeUnit.SECONDS);
        return result;
    }

    /**
     * 获取美股基金列表及其当前时段的估算涨幅
     *
     * <p>查询 market_region='US' 的基金，计算基于持仓的实时估算涨幅。
     * 结果缓存在 Redis 中，交易时段 30 秒过期，非交易时段 5 分钟过期。</p>
     *
     * @param limit 返回数量限制，默认 50
     * @return 美股基金列表，每项包含基金基本信息和估算涨幅
     */
    public List<Map<String, Object>> getUSFundEstimates(int limit) {
        if (limit <= 0) limit = 50;

        String cacheKey = CACHE_KEY_FUNDS + ":" + limit;

        // 尝试读取缓存
        List<Map<String, Object>> cached = redisCacheService.get(cacheKey, new TypeReference<>() {});
        if (cached != null) return cached;

        // 查询美股基金
        QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("market_region", "US")
                .last("LIMIT " + limit);
        List<FundInfoEntity> funds = fundInfoMapper.selectList(wrapper);

        if (funds.isEmpty()) {
            // fallback：使用名称关键词
            wrapper = new QueryWrapper<>();
            wrapper.and(w -> w
                    .like("fund_name", "美股").or()
                    .like("fund_name", "美国").or()
                    .like("fund_name", "纳斯达克").or()
                    .like("fund_name", "标普")
            ).last("LIMIT " + limit);
            funds = fundInfoMapper.selectList(wrapper);
        }

        LocalDate today = LocalDate.now();
        List<Map<String, Object>> result = new ArrayList<>();

        for (FundInfoEntity fund : funds) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("fundCode", fund.getFundCode());
            item.put("fundName", fund.getFundName());
            item.put("fundType", fund.getFundType());
            item.put("marketRegion", fund.getMarketRegion());

            // 获取最新净值
            FundNavEntity latestNav = getLatestNav(fund.getFundCode());
            if (latestNav != null) {
                item.put("nav", latestNav.getUnitNav() != null ? latestNav.getUnitNav().toPlainString() : "-");
                item.put("navDate", latestNav.getNavDate() != null ? latestNav.getNavDate().toString() : "-");
                item.put("dailyReturn", latestNav.getDailyReturn() != null ? latestNav.getDailyReturn().toPlainString() : "-");
            } else {
                item.put("nav", "-");
                item.put("navDate", "-");
                item.put("dailyReturn", "-");
            }

            // 计算基于持仓的估算涨幅
            try {
                UsSession session = tradingDayUtil.getUsSession();
                BigDecimal estimate = null;
                String sessionType = session.name();
                String source = "tiantian";

                // 盘前/盘后时段优先使用盘前报价数据
                if (session == UsSession.PRE_MARKET || session == UsSession.AFTER_HOURS) {
                    try {
                        Map<String, Object> preMarketResult = fundDataService.calculatePreMarketEstimateFromHoldings(fund.getFundCode());
                        Object preMarketReturn = preMarketResult.get("estimateReturn");
                        if (preMarketReturn instanceof BigDecimal bd && bd.compareTo(BigDecimal.ZERO) != 0) {
                            estimate = bd;
                            sessionType = (String) preMarketResult.getOrDefault("sessionType", session.name());
                            source = (String) preMarketResult.getOrDefault("source", "tiantian");
                        }
                    } catch (Exception e) {
                        log.debug("Pre-market estimate failed for {}, falling back to regular: {}", fund.getFundCode(), e.getMessage());
                    }
                }

                // 盘中或盘前估算失败时，使用普通估算
                if (estimate == null) {
                    estimate = fundDataService.calculateEstimateFromHoldings(fund.getFundCode());
                }

                if (estimate != null) {
                    item.put("estimateReturn", estimate.setScale(4, RoundingMode.HALF_UP).toPlainString());
                    item.put("isEstimate", true);
                    item.put("sessionType", sessionType);
                    item.put("source", source);
                } else {
                    item.put("estimateReturn", "-");
                    item.put("isEstimate", false);
                    item.put("sessionType", sessionType);
                }
            } catch (Exception e) {
                item.put("estimateReturn", "-");
                item.put("isEstimate", false);
            }

            // 批量预取持仓数据，避免后续逐只查询
            try {
                fundDataService.getHoldings(fund.getFundCode());
            } catch (Exception ignored) {}

            item.put("dataDate", today.toString());
            result.add(item);
        }

        // 缓存结果：交易时段 30 秒，非交易时段 5 分钟
        redisCacheService.setWithTradingAware(cacheKey, result, TRADING_CACHE_TTL, TimeUnit.SECONDS);
        log.debug("美股基金估算数据已缓存: {} 只基金", result.size());
        return result;
    }

    /**
     * 获取基金最新一条净值记录
     *
     * @param fundCode 基金代码
     * @return 最新净值记录，不存在时返回 null
     */
    private FundNavEntity getLatestNav(String fundCode) {
        return fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .isNotNull("unit_nav")
                        .orderByDesc("nav_date")
                        .last("LIMIT 1"));
    }
}
