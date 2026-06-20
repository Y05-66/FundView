package com.fundanalysis.domain.analysis;

import com.fundanalysis.domain.model.FundNav;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 基金收益率计算器
 *
 * <p>负责计算基金在不同时间维度下的收益率指标，包括：</p>
 * <ul>
 *   <li>区间收益率（近1月、近3月、近6月、近1年等）</li>
 *   <li>年化收益率（将任意周期的收益折算为年度收益率）</li>
 *   <li>今年以来收益率（YTD, Year-To-Date）</li>
 *   <li>成立以来收益率（自基金成立日至今的总收益）</li>
 * </ul>
 *
 * <p>所有收益率结果以百分比形式返回（如 12.34 表示 12.34%），
 * 使用 {@link BigDecimal} 精度为4位小数，采用 {@link RoundingMode#HALF_UP} 四舍五入。</p>
 *
 * @see RiskCalculator 风险指标计算器
 * @see HealthScoreCalculator 健康评分计算器（使用本类计算收益维度分数）
 */
@Slf4j
@Component
public class ReturnCalculator {

    /** 计算结果的小数精度位数 */
    private static final int SCALE = 4;

    /**
     * 计算指定天数的区间收益率
     *
     * <p>从净值序列中查找距最新日期约 {@code days} 天前的净值作为起始值，
     * 计算从起始日到最新日的收益率。如果找不到精确匹配的日期，
     * 则取目标日期之后最近的一个交易日净值。</p>
     *
     * <p>计算公式：收益率(%) = (最新净值 - 起始净值) / 起始净值 × 100</p>
     *
     * @param navSeries 按日期升序排列的基金净值序列，不能为空且至少需要2条数据
     * @param days      回溯天数，如 30 表示近30天收益率，365 表示近1年收益率
     * @return 区间收益率（百分比），如 12.34 表示 12.34%；数据不足时返回 0
     */
    public BigDecimal calculatePeriodReturn(List<FundNav> navSeries, int days) {
        // 参数校验：净值序列为空或数据不足时返回零
        if (navSeries == null || navSeries.size() < 2) {
            return BigDecimal.ZERO;
        }

        // 获取最新净值记录
        FundNav latest = navSeries.get(navSeries.size() - 1);
        // 计算目标起始日期（最新日期往前推 days 天）
        LocalDate targetDate = latest.navDate().minusDays(days);

        // 查找目标日期之后最近的净值记录作为起始值
        // 使用 !isBefore 确保找到 >= targetDate 的第一条记录
        FundNav startNav = navSeries.stream()
                .filter(n -> !n.navDate().isBefore(targetDate))
                .findFirst()
                .orElse(navSeries.get(0));

        // 防止除零错误
        if (startNav.unitNav().compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }

        // 收益率(%) = (期末净值 - 期初净值) / 期初净值 × 100
        return latest.unitNav()
                .subtract(startNav.unitNav())
                .divide(startNav.unitNav(), SCALE, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100));
    }

    /**
     * 计算年化收益率
     *
     * <p>将基金净值序列首尾之间的总收益率折算为年度收益率，
     * 便于不同成立时间的基金之间进行横向比较。</p>
     *
     * <p>计算公式：年化收益率 = (1 + 总收益率) ^ (365 / 实际天数) - 1</p>
     * <p>其中：总收益率 = (期末净值 - 期初净值) / 期初净值</p>
     *
     * @param navSeries 按日期升序排列的基金净值序列，至少需要2条数据
     * @return 年化收益率（小数形式），如 0.1234 表示 12.34%；数据不足时返回 0
     */
    public BigDecimal calculateAnnualizedReturn(List<FundNav> navSeries) {
        if (navSeries == null || navSeries.size() < 2) {
            return BigDecimal.ZERO;
        }

        // 取首尾两条净值记录
        FundNav first = navSeries.get(0);
        FundNav last = navSeries.get(navSeries.size() - 1);

        // 计算首尾之间的实际天数
        long days = ChronoUnit.DAYS.between(first.navDate(), last.navDate());
        if (days <= 0) {
            return BigDecimal.ZERO;
        }

        // 计算总收益率（非百分比形式的小数）
        BigDecimal totalReturn = last.unitNav()
                .subtract(first.unitNav())
                .divide(first.unitNav(), SCALE, RoundingMode.HALF_UP);

        // 年化公式：(1 + totalReturn) ^ (365/days) - 1
        // 使用 Math.pow 进行幂运算，结果转回 BigDecimal 保留精度
        double annualized = Math.pow(1 + totalReturn.doubleValue(), 365.0 / days) - 1;
        return BigDecimal.valueOf(annualized).setScale(SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 计算今年以来（YTD）收益率
     *
     * <p>从当年1月1日起至最新净值日期的收益率，是衡量基金短期业绩表现的重要指标。</p>
     *
     * <p>计算公式：YTD收益率(%) = (最新净值 - 年初净值) / 年初净值 × 100</p>
     * <p>如果净值序列中不包含当年数据，则返回 0。</p>
     *
     * @param navSeries 按日期升序排列的基金净值序列，至少需要2条数据
     * @return 今年以来收益率（百分比），如 8.56 表示 8.56%；无年初数据时返回 0
     */
    public BigDecimal calculateYtdReturn(List<FundNav> navSeries) {
        if (navSeries == null || navSeries.size() < 2) {
            return BigDecimal.ZERO;
        }

        // 构造当年1月1日的日期
        LocalDate yearStart = LocalDate.of(LocalDate.now().getYear(), 1, 1);
        FundNav latest = navSeries.get(navSeries.size() - 1);

        // 查找年初（1月1日）之后的第一条净值记录作为年初净值
        FundNav yearStartNav = navSeries.stream()
                .filter(n -> !n.navDate().isBefore(yearStart))
                .findFirst()
                .orElse(null);

        // 无年初数据或年初净值为零时返回零
        if (yearStartNav == null || yearStartNav.unitNav().compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }

        // YTD收益率(%) = (最新净值 - 年初净值) / 年初净值 × 100
        return latest.unitNav()
                .subtract(yearStartNav.unitNav())
                .divide(yearStartNav.unitNav(), SCALE, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100));
    }

    /**
     * 计算成立以来收益率
     *
     * <p>从基金成立日（净值序列的第一条记录）至最新日期的总收益率，
     * 反映基金自诞生以来的累计表现。</p>
     *
     * <p>计算公式：成立以来收益率(%) = (最新净值 - 成立时净值) / 成立时净值 × 100</p>
     *
     * @param navSeries 按日期升序排列的基金净值序列，至少需要2条数据
     * @return 成立以来收益率（百分比），如 156.78 表示 156.78%；数据不足时返回 0
     */
    public BigDecimal calculateSinceSetupReturn(List<FundNav> navSeries) {
        if (navSeries == null || navSeries.size() < 2) {
            return BigDecimal.ZERO;
        }

        // 取首条为成立时净值，末条为最新净值
        FundNav first = navSeries.get(0);
        FundNav last = navSeries.get(navSeries.size() - 1);

        // 防止除零错误
        if (first.unitNav().compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }

        // 成立以来收益率(%) = (最新净值 - 成立时净值) / 成立时净值 × 100
        return last.unitNav()
                .subtract(first.unitNav())
                .divide(first.unitNav(), SCALE, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100));
    }
}
