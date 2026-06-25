package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.entity.UserPortfolioEntity;
import com.fundanalysis.infrastructure.persistence.entity.UserPortfolioItemEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.fundanalysis.infrastructure.persistence.mapper.UserPortfolioItemMapper;
import com.fundanalysis.infrastructure.persistence.mapper.UserPortfolioMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 基金组合管理服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PortfolioService {

    private final UserPortfolioMapper portfolioMapper;
    private final UserPortfolioItemMapper portfolioItemMapper;
    private final FundNavMapper fundNavMapper;
    private final FundDataService fundDataService;

    /**
     * 获取用户的所有组合
     */
    public List<Map<String, Object>> getUserPortfolios(Long userId) {
        List<UserPortfolioEntity> portfolios = portfolioMapper.selectList(
                new QueryWrapper<UserPortfolioEntity>()
                        .eq("user_id", userId)
                        .eq("status", 1)
                        .orderByDesc("updated_at"));

        return portfolios.stream().map(p -> {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", p.getId());
            map.put("name", p.getPortfolioName());
            map.put("description", p.getDescription());
            map.put("benchmarkCode", p.getBenchmarkCode());
            map.put("totalAmount", p.getTotalAmount());
            map.put("currentValue", p.getCurrentValue());
            map.put("totalReturn", p.getTotalReturn());
            map.put("createdAt", p.getCreatedAt());

            // 获取持仓数量
            long itemCount = portfolioItemMapper.selectCount(
                    new QueryWrapper<UserPortfolioItemEntity>()
                            .eq("portfolio_id", p.getId()));
            map.put("fundCount", itemCount);

            return map;
        }).toList();
    }

    /**
     * 获取组合详情（含持仓）
     */
    public Map<String, Object> getPortfolioDetail(Long portfolioId, Long userId) {
        UserPortfolioEntity portfolio = portfolioMapper.selectOne(
                new QueryWrapper<UserPortfolioEntity>()
                        .eq("id", portfolioId)
                        .eq("user_id", userId));
        if (portfolio == null) {
            throw new IllegalArgumentException("组合不存在");
        }

        List<UserPortfolioItemEntity> items = portfolioItemMapper.selectList(
                new QueryWrapper<UserPortfolioItemEntity>()
                        .eq("portfolio_id", portfolioId)
                        .orderByDesc("weight"));

        // 批量获取最新净值（避免N+1查询）
        List<String> fundCodes = items.stream()
                .map(UserPortfolioItemEntity::getFundCode)
                .collect(Collectors.toList());
        Map<String, BigDecimal> navMap = new HashMap<>();
        if (!fundCodes.isEmpty()) {
            List<com.fundanalysis.api.dto.FundNavDto> navs = fundDataService.getLatestNavs(fundCodes);
            for (com.fundanalysis.api.dto.FundNavDto nav : navs) {
                if (nav.getUnitNav() != null) {
                    navMap.put(nav.getFundCode(), nav.getUnitNav());
                }
            }
        }

        // 更新每个持仓的最新净值和市值
        BigDecimal totalValue = BigDecimal.ZERO;
        for (UserPortfolioItemEntity item : items) {
            BigDecimal latestNav = navMap.get(item.getFundCode());
            if (latestNav != null) {
                item.setLatestNav(latestNav);
                if (item.getCurrentShares() != null && item.getCurrentShares().compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal value = item.getCurrentShares().multiply(latestNav)
                            .setScale(2, RoundingMode.HALF_UP);
                    item.setCurrentValue(value);
                    totalValue = totalValue.add(value);

                    if (item.getBuyNav() != null && item.getBuyNav().compareTo(BigDecimal.ZERO) > 0) {
                        BigDecimal returnRate = latestNav.subtract(item.getBuyNav())
                                .divide(item.getBuyNav(), 4, RoundingMode.HALF_UP)
                                .multiply(new BigDecimal("100"));
                        item.setReturnRate(returnRate);
                    }
                }
            }
        }

        // 计算组合总市值（仅用于返回，不写入数据库——GET 请求不应有副作用）
        portfolio.setCurrentValue(totalValue);
        if (portfolio.getTotalAmount() != null && portfolio.getTotalAmount().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal totalReturn = totalValue.subtract(portfolio.getTotalAmount())
                    .divide(portfolio.getTotalAmount(), 4, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("100"));
            portfolio.setTotalReturn(totalReturn);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", portfolio.getId());
        result.put("name", portfolio.getPortfolioName());
        result.put("description", portfolio.getDescription());
        result.put("benchmarkCode", portfolio.getBenchmarkCode());
        result.put("totalAmount", portfolio.getTotalAmount());
        result.put("currentValue", totalValue);
        result.put("totalReturn", portfolio.getTotalReturn());
        result.put("items", items.stream().map(item -> {
            Map<String, Object> itemMap = new LinkedHashMap<>();
            itemMap.put("id", item.getId());
            itemMap.put("fundCode", item.getFundCode());
            itemMap.put("fundName", item.getFundName());
            itemMap.put("weight", item.getWeight());
            itemMap.put("investedAmount", item.getInvestedAmount());
            itemMap.put("currentShares", item.getCurrentShares());
            itemMap.put("currentValue", item.getCurrentValue());
            itemMap.put("returnRate", item.getReturnRate());
            itemMap.put("buyNav", item.getBuyNav());
            itemMap.put("latestNav", item.getLatestNav());
            return itemMap;
        }).toList());

        return result;
    }

    /**
     * 创建组合
     */
    @Transactional
    public Long createPortfolio(Long userId, String name, String description, String benchmarkCode,
                                 List<Map<String, Object>> funds) {
        // 验证权重总和为100
        BigDecimal totalWeight = funds.stream()
                .map(f -> new BigDecimal(f.get("weight").toString()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalWeight.compareTo(new BigDecimal("100")) != 0) {
            throw new IllegalArgumentException("基金权重总和必须为100%，当前为" + totalWeight + "%");
        }

        UserPortfolioEntity portfolio = new UserPortfolioEntity();
        portfolio.setUserId(userId);
        portfolio.setPortfolioName(name);
        portfolio.setDescription(description);
        portfolio.setBenchmarkCode(benchmarkCode != null ? benchmarkCode : "000300");
        portfolio.setTotalAmount(BigDecimal.ZERO);
        portfolio.setCurrentValue(BigDecimal.ZERO);
        portfolio.setTotalReturn(BigDecimal.ZERO);
        portfolio.setStatus(1);
        portfolioMapper.insert(portfolio);

        // 添加持仓
        for (Map<String, Object> fund : funds) {
            UserPortfolioItemEntity item = new UserPortfolioItemEntity();
            item.setPortfolioId(portfolio.getId());
            item.setFundCode(fund.get("fundCode").toString());
            item.setFundName(fund.getOrDefault("fundName", "").toString());
            item.setWeight(new BigDecimal(fund.get("weight").toString()));
            item.setInvestedAmount(BigDecimal.ZERO);
            item.setCurrentShares(BigDecimal.ZERO);
            item.setCurrentValue(BigDecimal.ZERO);
            item.setReturnRate(BigDecimal.ZERO);
            portfolioItemMapper.insert(item);
        }

        log.info("创建组合成功: userId={}, portfolioId={}, name={}", userId, portfolio.getId(), name);
        return portfolio.getId();
    }

    /**
     * 更新组合
     */
    @Transactional
    public void updatePortfolio(Long portfolioId, Long userId, String name, String description) {
        UserPortfolioEntity portfolio = portfolioMapper.selectOne(
                new QueryWrapper<UserPortfolioEntity>()
                        .eq("id", portfolioId)
                        .eq("user_id", userId));
        if (portfolio == null) {
            throw new IllegalArgumentException("组合不存在");
        }
        if (name != null) portfolio.setPortfolioName(name);
        if (description != null) portfolio.setDescription(description);
        portfolioMapper.updateById(portfolio);
    }

    /**
     * 删除组合（软删除）
     */
    @Transactional
    public void deletePortfolio(Long portfolioId, Long userId) {
        UserPortfolioEntity portfolio = portfolioMapper.selectOne(
                new QueryWrapper<UserPortfolioEntity>()
                        .eq("id", portfolioId)
                        .eq("user_id", userId));
        if (portfolio == null) {
            throw new IllegalArgumentException("组合不存在");
        }
        portfolio.setStatus(2); // 归档
        portfolioMapper.updateById(portfolio);
    }

    /**
     * 添加持仓到组合
     */
    @Transactional
    public void addFundToPortfolio(Long portfolioId, Long userId, String fundCode, String fundName, BigDecimal weight) {
        UserPortfolioEntity portfolio = portfolioMapper.selectOne(
                new QueryWrapper<UserPortfolioEntity>()
                        .eq("id", portfolioId)
                        .eq("user_id", userId));
        if (portfolio == null) {
            throw new IllegalArgumentException("组合不存在");
        }

        // 检查是否已存在
        Long count = portfolioItemMapper.selectCount(
                new QueryWrapper<UserPortfolioItemEntity>()
                        .eq("portfolio_id", portfolioId)
                        .eq("fund_code", fundCode));
        if (count > 0) {
            throw new IllegalArgumentException("该基金已在组合中");
        }

        UserPortfolioItemEntity item = new UserPortfolioItemEntity();
        item.setPortfolioId(portfolioId);
        item.setFundCode(fundCode);
        item.setFundName(fundName);
        item.setWeight(weight);
        item.setInvestedAmount(BigDecimal.ZERO);
        item.setCurrentShares(BigDecimal.ZERO);
        item.setCurrentValue(BigDecimal.ZERO);
        item.setReturnRate(BigDecimal.ZERO);
        portfolioItemMapper.insert(item);
    }

    /**
     * 从组合移除持仓
     */
    @Transactional
    public void removeFundFromPortfolio(Long portfolioId, Long userId, String fundCode) {
        UserPortfolioEntity portfolio = portfolioMapper.selectOne(
                new QueryWrapper<UserPortfolioEntity>()
                        .eq("id", portfolioId)
                        .eq("user_id", userId));
        if (portfolio == null) {
            throw new IllegalArgumentException("组合不存在");
        }

        portfolioItemMapper.delete(
                new QueryWrapper<UserPortfolioItemEntity>()
                        .eq("portfolio_id", portfolioId)
                        .eq("fund_code", fundCode));
    }

    /**
     * 获取组合 vs 基准对比数据
     */
    public Map<String, Object> getPortfolioBenchmarkComparison(Long portfolioId, Long userId, int days) {
        UserPortfolioEntity portfolio = portfolioMapper.selectOne(
                new QueryWrapper<UserPortfolioEntity>()
                        .eq("id", portfolioId)
                        .eq("user_id", userId));
        if (portfolio == null) {
            throw new IllegalArgumentException("组合不存在");
        }

        List<UserPortfolioItemEntity> items = portfolioItemMapper.selectList(
                new QueryWrapper<UserPortfolioItemEntity>()
                        .eq("portfolio_id", portfolioId));

        // 计算组合收益（按加权平均）
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(days);

        List<Map<String, Object>> portfolioReturns = new ArrayList<>();
        List<Map<String, Object>> benchmarkReturns = new ArrayList<>();

        // 简化：计算最近N天的收益率
        for (int i = 0; i <= days; i += Math.max(1, days / 30)) {
            LocalDate date = startDate.plusDays(i);

            // 组合加权收益
            BigDecimal weightedReturn = BigDecimal.ZERO;
            BigDecimal totalWeight = BigDecimal.ZERO;
            for (UserPortfolioItemEntity item : items) {
                FundNavEntity nav = fundNavMapper.selectOne(
                        new QueryWrapper<FundNavEntity>()
                                .eq("fund_code", item.getFundCode())
                                .eq("nav_date", date)
                                .eq("is_estimate", 0)
                                .last("LIMIT 1"));
                if (nav != null && nav.getDailyReturn() != null) {
                    weightedReturn = weightedReturn.add(
                            nav.getDailyReturn().multiply(item.getWeight()).divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP));
                    totalWeight = totalWeight.add(item.getWeight());
                }
            }
            if (totalWeight.compareTo(BigDecimal.ZERO) > 0) {
                Map<String, Object> point = new LinkedHashMap<>();
                point.put("date", date.toString());
                point.put("value", weightedReturn.setScale(4, RoundingMode.HALF_UP));
                portfolioReturns.add(point);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("portfolioName", portfolio.getPortfolioName());
        result.put("benchmarkCode", portfolio.getBenchmarkCode());
        result.put("days", days);
        result.put("portfolioReturns", portfolioReturns);

        return result;
    }
}
