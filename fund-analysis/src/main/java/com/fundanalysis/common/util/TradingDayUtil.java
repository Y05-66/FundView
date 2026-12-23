package com.fundanalysis.common.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 交易日判断工具类
 *
 * <p>用于判断中国A股市场的交易日、开盘时间、数据抓取时间窗口等。
 * 该工具类是定时任务调度（{@code DataSchedulerService}）的核心依赖，
 * 决定了系统在何时抓取估值数据、何时抓取实际净值。</p>
 *
 * <h3>交易日判断逻辑</h3>
 * <ol>
 *   <li>排除法定节假日（元旦、春节、清明、劳动节、端午、中秋、国庆）</li>
 *   <li>检查调休工作日（周末补班日，股市跟随社会面开市）</li>
 *   <li>排除普通周末（周六、周日）</li>
 *   <li>剩余日期即为交易日</li>
 * </ol>
 *
 * <h3>数据抓取时间窗口</h3>
 * <ul>
 *   <li><b>估值时间段（9:25-19:00）</b>：盘中估值数据，由持仓股票实时行情推算，is_estimate=1</li>
 *   <li><b>实际涨幅时间段（19:00-22:00）</b>：基金公司公布的实际净值，is_estimate=0</li>
 *   <li><b>非交易日</b>：不抓取数据，前端显示上一个交易日的实际涨幅</li>
 * </ul>
 *
 * <h3>节假日数据维护说明</h3>
 * <p>节假日数据由 {@link HolidayApiClient} 从第三方 API 自动获取（timor.tech），
 * 启动时异步预加载当年和次年数据，每日凌晨定时刷新，另提供管理员手动刷新接口。</p>
 * <p>本类内置的静态数据（{@code HOLIDAYS_YYYY}、{@code SPECIAL_HOLIDAYS_YYYY}）仅作为
 * 远程 API 不可用时的降级兜底，正常情况下以动态获取的节假日数据为准。</p>
 *
 * @see com.fundanalysis.infrastructure.dataprovider.TiantianFundDataSourceAdapter 数据源适配器
 * @see HolidayApiClient 节假日数据远程获取客户端
 */
@Slf4j
@Component
public class TradingDayUtil {

    /** 节假日数据远程获取客户端（动态数据优先，静态数据兜底） */
    @Autowired
    private HolidayApiClient holidayApiClient;

    // ==================== 节假日数据定义 ====================

    /** 2025年中国法定节假日（A股休市日） */
    private static final Set<LocalDate> HOLIDAYS_2025 = new HashSet<>();

    /**
     * 2025年调休工作日（周末补班日）
     * 这些日期虽然是周末，但社会面正常上班，股市也跟随开市
     */
    private static final Set<LocalDate> SPECIAL_HOLIDAYS_2025 = new HashSet<>();

    /** 2026年中国法定节假日（A股休市日） */
    private static final Set<LocalDate> HOLIDAYS_2026 = new HashSet<>();

    /**
     * 2026年调休工作日（周末补班日）
     * 这些日期虽然是周末，但社会面正常上班，股市也跟随开市
     */
    private static final Set<LocalDate> SPECIAL_HOLIDAYS_2026 = new HashSet<>();

    /** 2027年中国法定节假日（A股休市日） */
    private static final Set<LocalDate> HOLIDAYS_2027 = new HashSet<>();

    /**
     * 2027年调休工作日（周末补班日）
     * 这些日期虽然是周末，但社会面正常上班，股市也跟随开市
     */
    private static final Set<LocalDate> SPECIAL_HOLIDAYS_2027 = new HashSet<>();

    static {
        // ==================== 2025年法定节假日 ====================
        // 元旦：1天
        HOLIDAYS_2025.add(LocalDate.of(2025, 1, 1));
        // 春节：1月28日-2月4日，共8天
        HOLIDAYS_2025.add(LocalDate.of(2025, 1, 28));
        HOLIDAYS_2025.add(LocalDate.of(2025, 1, 29));
        HOLIDAYS_2025.add(LocalDate.of(2025, 1, 30));
        HOLIDAYS_2025.add(LocalDate.of(2025, 1, 31));
        HOLIDAYS_2025.add(LocalDate.of(2025, 2, 1));
        HOLIDAYS_2025.add(LocalDate.of(2025, 2, 2));
        HOLIDAYS_2025.add(LocalDate.of(2025, 2, 3));
        HOLIDAYS_2025.add(LocalDate.of(2025, 2, 4));
        // 清明节：4月4日-6日，共3天
        HOLIDAYS_2025.add(LocalDate.of(2025, 4, 4));
        HOLIDAYS_2025.add(LocalDate.of(2025, 4, 5));
        HOLIDAYS_2025.add(LocalDate.of(2025, 4, 6));
        // 劳动节：5月1日-5日，共5天
        HOLIDAYS_2025.add(LocalDate.of(2025, 5, 1));
        HOLIDAYS_2025.add(LocalDate.of(2025, 5, 2));
        HOLIDAYS_2025.add(LocalDate.of(2025, 5, 3));
        HOLIDAYS_2025.add(LocalDate.of(2025, 5, 4));
        HOLIDAYS_2025.add(LocalDate.of(2025, 5, 5));
        // 端午节：5月31日-6月2日，共3天
        HOLIDAYS_2025.add(LocalDate.of(2025, 5, 31));
        HOLIDAYS_2025.add(LocalDate.of(2025, 6, 1));
        HOLIDAYS_2025.add(LocalDate.of(2025, 6, 2));
        // 中秋节+国庆节：10月1日-8日，共8天
        HOLIDAYS_2025.add(LocalDate.of(2025, 10, 1));
        HOLIDAYS_2025.add(LocalDate.of(2025, 10, 2));
        HOLIDAYS_2025.add(LocalDate.of(2025, 10, 3));
        HOLIDAYS_2025.add(LocalDate.of(2025, 10, 4));
        HOLIDAYS_2025.add(LocalDate.of(2025, 10, 5));
        HOLIDAYS_2025.add(LocalDate.of(2025, 10, 6));
        HOLIDAYS_2025.add(LocalDate.of(2025, 10, 7));
        HOLIDAYS_2025.add(LocalDate.of(2025, 10, 8));

        // ==================== 2025年调休工作日（周末补班，股市跟随开市） ====================
        // 春节调休
        SPECIAL_HOLIDAYS_2025.add(LocalDate.of(2025, 1, 26)); // 周日，春节前调休补班
        SPECIAL_HOLIDAYS_2025.add(LocalDate.of(2025, 2, 8));  // 周六，春节后调休补班
        // 清明节调休
        SPECIAL_HOLIDAYS_2025.add(LocalDate.of(2025, 4, 7));  // 周一，清明节后调休补班
        // 劳动节调休
        SPECIAL_HOLIDAYS_2025.add(LocalDate.of(2025, 4, 27)); // 周日，劳动节前调休补班
        // 端午节调休
        SPECIAL_HOLIDAYS_2025.add(LocalDate.of(2025, 5, 25)); // 周日，端午节前调休补班
        // 国庆节调休
        SPECIAL_HOLIDAYS_2025.add(LocalDate.of(2025, 9, 28)); // 周日，国庆节前调休补班
        SPECIAL_HOLIDAYS_2025.add(LocalDate.of(2025, 10, 11)); // 周六，国庆节后调休补班

        // ==================== 2026年法定节假日 ====================
        // 元旦：1月1日-3日，共3天
        HOLIDAYS_2026.add(LocalDate.of(2026, 1, 1));
        HOLIDAYS_2026.add(LocalDate.of(2026, 1, 2));
        HOLIDAYS_2026.add(LocalDate.of(2026, 1, 3));
        // 春节：2月17日-25日，共9天
        HOLIDAYS_2026.add(LocalDate.of(2026, 2, 17));
        HOLIDAYS_2026.add(LocalDate.of(2026, 2, 18));
        HOLIDAYS_2026.add(LocalDate.of(2026, 2, 19));
        HOLIDAYS_2026.add(LocalDate.of(2026, 2, 20));
        HOLIDAYS_2026.add(LocalDate.of(2026, 2, 21));
        HOLIDAYS_2026.add(LocalDate.of(2026, 2, 22));
        HOLIDAYS_2026.add(LocalDate.of(2026, 2, 23));
        HOLIDAYS_2026.add(LocalDate.of(2026, 2, 24));
        HOLIDAYS_2026.add(LocalDate.of(2026, 2, 25));
        // 清明节：4月4日-6日，共3天
        HOLIDAYS_2026.add(LocalDate.of(2026, 4, 4));
        HOLIDAYS_2026.add(LocalDate.of(2026, 4, 5));
        HOLIDAYS_2026.add(LocalDate.of(2026, 4, 6));
        // 劳动节：5月1日-5日，共5天
        HOLIDAYS_2026.add(LocalDate.of(2026, 5, 1));
        HOLIDAYS_2026.add(LocalDate.of(2026, 5, 2));
        HOLIDAYS_2026.add(LocalDate.of(2026, 5, 3));
        HOLIDAYS_2026.add(LocalDate.of(2026, 5, 4));
        HOLIDAYS_2026.add(LocalDate.of(2026, 5, 5));
        // 端午节：6月19日-21日，共3天
        HOLIDAYS_2026.add(LocalDate.of(2026, 6, 19));
        HOLIDAYS_2026.add(LocalDate.of(2026, 6, 20));
        HOLIDAYS_2026.add(LocalDate.of(2026, 6, 21));
        // 中秋节：9月25日-27日，共3天
        HOLIDAYS_2026.add(LocalDate.of(2026, 9, 25));
        HOLIDAYS_2026.add(LocalDate.of(2026, 9, 26));
        HOLIDAYS_2026.add(LocalDate.of(2026, 9, 27));
        // 国庆节：10月1日-8日，共8天
        HOLIDAYS_2026.add(LocalDate.of(2026, 10, 1));
        HOLIDAYS_2026.add(LocalDate.of(2026, 10, 2));
        HOLIDAYS_2026.add(LocalDate.of(2026, 10, 3));
        HOLIDAYS_2026.add(LocalDate.of(2026, 10, 4));
        HOLIDAYS_2026.add(LocalDate.of(2026, 10, 5));
        HOLIDAYS_2026.add(LocalDate.of(2026, 10, 6));
        HOLIDAYS_2026.add(LocalDate.of(2026, 10, 7));
        HOLIDAYS_2026.add(LocalDate.of(2026, 10, 8));

        // ==================== 2026年调休工作日（周末补班，股市跟随开市） ====================
        // 春节调休
        SPECIAL_HOLIDAYS_2026.add(LocalDate.of(2026, 2, 14)); // 周六，春节前调休补班
        SPECIAL_HOLIDAYS_2026.add(LocalDate.of(2026, 2, 28)); // 周六，春节后调休补班
        // 清明节调休
        SPECIAL_HOLIDAYS_2026.add(LocalDate.of(2026, 4, 11)); // 周六，清明节后调休补班
        // 劳动节调休
        SPECIAL_HOLIDAYS_2026.add(LocalDate.of(2026, 4, 26)); // 周日，劳动节前调休补班
        // 端午节调休（2026年6月14日周日不补班，股市休市）
        // 中秋节调休
        SPECIAL_HOLIDAYS_2026.add(LocalDate.of(2026, 9, 20)); // 周日，中秋节前调休补班
        // 国庆节调休
        SPECIAL_HOLIDAYS_2026.add(LocalDate.of(2026, 10, 10)); // 周六，国庆节后调休补班

        // ==================== 2027年法定节假日 ====================
        // 元旦：1月1日-3日，共3天
        HOLIDAYS_2027.add(LocalDate.of(2027, 1, 1));
        HOLIDAYS_2027.add(LocalDate.of(2027, 1, 2));
        HOLIDAYS_2027.add(LocalDate.of(2027, 1, 3));
        // 春节：2月5日-13日，共9天
        HOLIDAYS_2027.add(LocalDate.of(2027, 2, 5));
        HOLIDAYS_2027.add(LocalDate.of(2027, 2, 6));
        HOLIDAYS_2027.add(LocalDate.of(2027, 2, 7));
        HOLIDAYS_2027.add(LocalDate.of(2027, 2, 8));
        HOLIDAYS_2027.add(LocalDate.of(2027, 2, 9));
        HOLIDAYS_2027.add(LocalDate.of(2027, 2, 10));
        HOLIDAYS_2027.add(LocalDate.of(2027, 2, 11));
        HOLIDAYS_2027.add(LocalDate.of(2027, 2, 12));
        HOLIDAYS_2027.add(LocalDate.of(2027, 2, 13));
        // 清明节：4月3日-5日，共3天
        HOLIDAYS_2027.add(LocalDate.of(2027, 4, 3));
        HOLIDAYS_2027.add(LocalDate.of(2027, 4, 4));
        HOLIDAYS_2027.add(LocalDate.of(2027, 4, 5));
        // 劳动节：5月1日-5日，共5天
        HOLIDAYS_2027.add(LocalDate.of(2027, 5, 1));
        HOLIDAYS_2027.add(LocalDate.of(2027, 5, 2));
        HOLIDAYS_2027.add(LocalDate.of(2027, 5, 3));
        HOLIDAYS_2027.add(LocalDate.of(2027, 5, 4));
        HOLIDAYS_2027.add(LocalDate.of(2027, 5, 5));
        // 端午节：6月9日，共1天
        HOLIDAYS_2027.add(LocalDate.of(2027, 6, 9));
        // 中秋节：9月15日，共1天
        HOLIDAYS_2027.add(LocalDate.of(2027, 9, 15));
        // 国庆节：10月1日-7日，共7天
        HOLIDAYS_2027.add(LocalDate.of(2027, 10, 1));
        HOLIDAYS_2027.add(LocalDate.of(2027, 10, 2));
        HOLIDAYS_2027.add(LocalDate.of(2027, 10, 3));
        HOLIDAYS_2027.add(LocalDate.of(2027, 10, 4));
        HOLIDAYS_2027.add(LocalDate.of(2027, 10, 5));
        HOLIDAYS_2027.add(LocalDate.of(2027, 10, 6));
        HOLIDAYS_2027.add(LocalDate.of(2027, 10, 7));

        // ==================== 2027年调休工作日（周末补班，股市跟随开市） ====================
        // 春节调休
        SPECIAL_HOLIDAYS_2027.add(LocalDate.of(2027, 1, 31)); // 周日，春节前调休补班
        SPECIAL_HOLIDAYS_2027.add(LocalDate.of(2027, 2, 14)); // 周日，春节后调休补班
        // 劳动节调休
        SPECIAL_HOLIDAYS_2027.add(LocalDate.of(2027, 5, 8)); // 周六，劳动节后调休补班
        // 国庆节调休
        SPECIAL_HOLIDAYS_2027.add(LocalDate.of(2027, 9, 26)); // 周日，国庆节前调休补班
        SPECIAL_HOLIDAYS_2027.add(LocalDate.of(2027, 10, 9)); // 周六，国庆节后调休补班
    }

    /**
     * 判断指定日期是否为A股交易日
     *
     * <p>交易日判断逻辑：</p>
     * <ol>
     *   <li>如果该日期是法定节假日，则不是交易日</li>
     *   <li>如果该日期是调休工作日（周末补班日），则是交易日（股市跟随开市）</li>
     *   <li>否则判断是否为普通工作日（周一至周五）</li>
     * </ol>
     *
     * @param date 要判断的日期
     * @return true 表示是交易日（股市开市），false 表示非交易日（股市休市）
     */
    public boolean isTradingDay(LocalDate date) {
        // 第一步：排除法定节假日（无论周几都是休市）
        if (isHoliday(date)) {
            return false;
        }

        // 第二步：检查调休工作日（周末补班日，股市跟随社会面开市）
        if (isSpecialWorkingDay(date)) {
            return true;
        }

        // 第三步：判断是否为普通工作日（周一到周五）
        DayOfWeek dayOfWeek = date.getDayOfWeek();
        return dayOfWeek != DayOfWeek.SATURDAY && dayOfWeek != DayOfWeek.SUNDAY;
    }

    /**
     * 判断指定日期是否为法定节假日
     *
     * <p>优先使用动态获取的节假日数据（{@link HolidayApiClient}），
     * 动态数据缺失该年份时回退到内置静态数据兜底。
     * 节假日数据来源：timor.tech API / 国务院办公厅每年发布的节假日安排通知。</p>
     *
     * @param date 要判断的日期
     * @return true 表示是法定节假日（股市休市），false 表示不是
     */
    private boolean isHoliday(LocalDate date) {
        int year = date.getYear();

        // 动态数据优先（仅查缓存，不阻塞网络）
        HolidayApiClient.YearHolidayData dynamicData = getDynamicHolidayData(year);
        if (dynamicData != null) {
            return dynamicData.getHolidays().contains(date);
        }

        // 静态数据兜底
        if (year == 2025) {
            return HOLIDAYS_2025.contains(date);
        } else if (year == 2026) {
            return HOLIDAYS_2026.contains(date);
        } else if (year == 2027) {
            return HOLIDAYS_2027.contains(date);
        }
        if (year >= 2028 && date.getMonthValue() == 1 && date.getDayOfMonth() == 1) {
            log.warn("警告: {}年节假日数据尚未获取成功，节假日判断可能不准确", year);
        }
        return false;
    }

    /**
     * 判断指定日期是否为调休工作日（周末补班日）
     *
     * <p>调休工作日是指为了凑长假而需要在周末上班的日子。
     * 在这些日期上，A股市场跟随社会面正常开市交易。</p>
     *
     * @param date 要判断的日期
     * @return true 表示是调休工作日（股市跟随开市），false 表示不是
     */
    private boolean isSpecialWorkingDay(LocalDate date) {
        int year = date.getYear();

        // 动态数据优先（仅查缓存，不阻塞网络）
        HolidayApiClient.YearHolidayData dynamicData = getDynamicHolidayData(year);
        if (dynamicData != null) {
            return dynamicData.getSpecialWorkingDays().contains(date);
        }

        // 静态数据兜底
        if (year == 2025) {
            return SPECIAL_HOLIDAYS_2025.contains(date);
        } else if (year == 2026) {
            return SPECIAL_HOLIDAYS_2026.contains(date);
        } else if (year == 2027) {
            return SPECIAL_HOLIDAYS_2027.contains(date);
        }
        return false;
    }

    /**
     * 获取指定年份的动态节假日数据（仅查缓存，不触发网络请求）
     *
     * @param year 年份
     * @return 动态节假日数据，未命中缓存返回 null
     */
    private HolidayApiClient.YearHolidayData getDynamicHolidayData(int year) {
        if (holidayApiClient == null) {
            return null;
        }
        try {
            return holidayApiClient.getCachedYearData(year);
        } catch (Exception e) {
            log.warn("读取动态节假日数据异常(年份={}): {}", year, e.getMessage());
            return null;
        }
    }

    /**
     * 获取指定年份完整的节假日与调休工作日数据（供前端公开接口返回）
     *
     * <p>动态获取的数据优先；动态数据缺失该年份时，合并内置静态数据兜底，保证前端总是能获得完整数据。</p>
     *
     * @param year 年份
     * @return 合并后的年度节假日数据，静态数据也缺失时返回空集合数据（不含 null）
     */
    public HolidayApiClient.YearHolidayData getYearHolidayData(int year) {
        HolidayApiClient.YearHolidayData dynamicData = getDynamicHolidayData(year);
        Set<LocalDate> holidays = dynamicData != null ? dynamicData.getHolidays() : new HashSet<>();
        Set<LocalDate> specialWorkingDays = dynamicData != null ? dynamicData.getSpecialWorkingDays() : new HashSet<>();
        if (dynamicData == null) {
            if (year == 2025) {
                holidays = HOLIDAYS_2025;
                specialWorkingDays = SPECIAL_HOLIDAYS_2025;
            } else if (year == 2026) {
                holidays = HOLIDAYS_2026;
                specialWorkingDays = SPECIAL_HOLIDAYS_2026;
            } else if (year == 2027) {
                holidays = HOLIDAYS_2027;
                specialWorkingDays = SPECIAL_HOLIDAYS_2027;
            }
        }
        return new HolidayApiClient.YearHolidayData(year, new HashSet<>(holidays), new HashSet<>(specialWorkingDays));
    }

    /**
     * 获取指定日期的上一个交易日
     *
     * <p>从指定日期往前逐日查找，跳过所有非交易日（节假日、周末），
     * 直到找到最近的一个交易日。用于获取前一交易日的净值数据。</p>
     *
     * @param date 参考日期
     * @return 上一个交易日的日期
     */
    public LocalDate getPreviousTradingDay(LocalDate date) {
        LocalDate prev = date.minusDays(1);
        while (!isTradingDay(prev)) {
            prev = prev.minusDays(1);
        }
        return prev;
    }

    /**
     * 获取指定日期的下一个交易日
     *
     * <p>从指定日期往后逐日查找，跳过所有非交易日（节假日、周末），
     * 直到找到最近的一个交易日。</p>
     *
     * @param date 参考日期
     * @return 下一个交易日的日期
     */
    public LocalDate getNextTradingDay(LocalDate date) {
        LocalDate next = date.plusDays(1);
        while (!isTradingDay(next)) {
            next = next.plusDays(1);
        }
        return next;
    }

    /**
     * 判断当前时间是否在盘中估值抓取时间段（交易日 9:25-19:00）
     *
     * <p>在估值时间段内，系统每1分钟从东方财富抓取基金的盘中估值数据（is_estimate=1）。
     * 估值数据是基于基金最新公布的持仓信息和实时股票行情推算的，仅供参考，
     * 与最终公布的实际净值可能存在偏差。</p>
     *
     * <p>判断逻辑：必须同时满足两个条件：</p>
     * <ol>
     *   <li>当天是交易日</li>
     *   <li>当前时间在 9:25 到 19:00 之间</li>
     * </ol>
     *
     * @return true 表示当前处于估值时间段，应抓取估值数据
     */
    public boolean isEstimateTimeWindow() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        // 非交易日不抓取任何数据
        if (!isTradingDay(today)) {
            return false;
        }
        // 判断当前时间是否在 9:25-19:00 范围内（包含9:25整点）
        LocalTime now = LocalTime.now(ZoneId.of("Asia/Shanghai"));
        return !now.isBefore(LocalTime.of(9, 25)) && now.isBefore(LocalTime.of(19, 0));
    }

    /**
     * 判断当前时间是否在实际净值抓取时间段（交易日 19:00-22:00）
     *
     * <p>在实际净值时间段内，系统每30秒从东方财富抓取基金公司公布的实际净值（is_estimate=0）。
     * 基金公司通常在交易日收盘后（19:00左右）陆续公布当日的实际单位净值。</p>
     *
     * <p>判断逻辑：必须同时满足两个条件：</p>
     * <ol>
     *   <li>当天是交易日</li>
     *   <li>当前时间在 19:00 到 22:00 之间</li>
     * </ol>
     *
     * @return true 表示当前处于实际净值抓取时间段
     */
    public boolean isActualNavTimeWindow() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        // 非交易日不抓取任何数据
        if (!isTradingDay(today)) {
            return false;
        }
        // 判断当前时间是否在 19:00-22:00 范围内
        LocalTime now = LocalTime.now(ZoneId.of("Asia/Shanghai"));
        return now.isAfter(LocalTime.of(19, 0)) && now.isBefore(LocalTime.of(22, 0));
    }

    /**
     * 判断当前是否为交易日开盘时间（交易日 9:25-15:00）
     *
     * <p>A股交易时间：上午 9:30-11:30，下午 13:00-15:00。
     * 本方法使用 9:25 作为起始时间（包含集合竞价阶段），15:00 作为结束时间。</p>
     *
     * <p>可用于判断是否在交易时段内展示实时行情、触发交易相关操作等。</p>
     *
     * @return true 表示当前处于交易日开盘时间
     */
    public boolean isTradingHours() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        // 非交易日不处于开盘时间
        if (!isTradingDay(today)) {
            return false;
        }
        // 判断当前时间是否在 9:25-15:00 范围内
        LocalTime now = LocalTime.now(ZoneId.of("Asia/Shanghai"));
        return !now.isBefore(LocalTime.of(9, 25)) && now.isBefore(LocalTime.of(15, 0));
    }

    // ==================== A股交易时段判断 ====================

    /** A股时区 */
    private static final ZoneId CHINA_SHANGHAI = ZoneId.of("Asia/Shanghai");

    /**
     * A股交易时段枚举
     */
    public enum AShareSession {
        /** 集合竞价 9:15-9:25 */
        AUCTION("集合竞价"),
        /** 盘中交易 9:30-11:30, 13:00-15:00 */
        TRADING("盘中"),
        /** 午间休市 11:30-13:00 */
        LUNCH_BREAK("午间休市"),
        /** 已收盘 15:00-次日9:15 */
        CLOSED("已收盘");

        private final String label;

        AShareSession(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    /**
     * 获取当前A股交易时段
     *
     * <p>A股交易时段（北京时间）：</p>
     * <ul>
     *   <li>集合竞价：9:15-9:25</li>
     *   <li>盘中：9:30-11:30, 13:00-15:00</li>
     *   <li>午间休市：11:30-13:00</li>
     *   <li>已收盘：15:00-次日9:15</li>
     * </ul>
     *
     * @return 当前A股交易时段枚举值
     */
    public AShareSession getAShareSession() {
        LocalDate today = LocalDate.now(CHINA_SHANGHAI);
        LocalTime now = LocalTime.now(CHINA_SHANGHAI);
        int timeNum = now.getHour() * 100 + now.getMinute();

        // 非交易日已收盘
        if (!isTradingDay(today)) {
            return AShareSession.CLOSED;
        }

        // 集合竞价：9:15-9:25
        if (timeNum >= 915 && timeNum < 925) {
            return AShareSession.AUCTION;
        }
        // 盘中上午：9:30-11:30
        if (timeNum >= 930 && timeNum < 1130) {
            return AShareSession.TRADING;
        }
        // 午间休市：11:30-13:00
        if (timeNum >= 1130 && timeNum < 1300) {
            return AShareSession.LUNCH_BREAK;
        }
        // 盘中下午：13:00-15:00
        if (timeNum >= 1300 && timeNum < 1500) {
            return AShareSession.TRADING;
        }
        // 其他时间已收盘
        return AShareSession.CLOSED;
    }

    /**
     * 判断当前是否处于A股集合竞价时段（9:15-9:25）
     *
     * @return true 表示当前处于A股集合竞价时段
     */
    public boolean isAShareAuctionWindow() {
        return getAShareSession() == AShareSession.AUCTION;
    }

    /**
     * 检查指定年份的节假日数据是否已配置
     *
     * <p>用于系统启动时验证节假日数据完整性，避免因缺少数据导致交易日判断错误。</p>
     *
     * @param year 年份
     * @return true 表示该年份的节假日数据已配置，false 表示未配置
     */
    public boolean isHolidayDataAvailable(int year) {
        // 动态数据可用则该年份视为已配置
        if (getDynamicHolidayData(year) != null) {
            return true;
        }
        if (year == 2025) {
            return !HOLIDAYS_2025.isEmpty();
        } else if (year == 2026) {
            return !HOLIDAYS_2026.isEmpty();
        } else if (year == 2027) {
            return !HOLIDAYS_2027.isEmpty();
        }
        return false;
    }

    /**
     * 获取指定年份已配置的节假日天数
     *
     * @param year 年份
     * @return 节假日天数，如果该年份未配置则返回 0
     */
    public int getHolidayCount(int year) {
        HolidayApiClient.YearHolidayData dynamicData = getDynamicHolidayData(year);
        if (dynamicData != null) {
            return dynamicData.getHolidayCount();
        }
        if (year == 2025) {
            return HOLIDAYS_2025.size();
        } else if (year == 2026) {
            return HOLIDAYS_2026.size();
        } else if (year == 2027) {
            return HOLIDAYS_2027.size();
        }
        return 0;
    }

    /**
     * 获取指定年份已配置的调休工作日天数
     *
     * @param year 年份
     * @return 调休工作日天数，如果该年份未配置则返回 0
     */
    public int getSpecialWorkingDayCount(int year) {
        HolidayApiClient.YearHolidayData dynamicData = getDynamicHolidayData(year);
        if (dynamicData != null) {
            return dynamicData.getSpecialWorkingDayCount();
        }
        if (year == 2025) {
            return SPECIAL_HOLIDAYS_2025.size();
        } else if (year == 2026) {
            return SPECIAL_HOLIDAYS_2026.size();
        } else if (year == 2027) {
            return SPECIAL_HOLIDAYS_2027.size();
        }
        return 0;
    }

    /**
     * 手动触发节假日数据刷新（当年和次年）
     *
     * <p>由管理员接口调用，在国务院发布最新节假日安排后立即更新动态数据。
     * 刷新失败时不影响静态兜底数据，系统仍可正常运行。</p>
     *
     * @param years 可选年份列表，为空时刷新当年及次年
     * @return 成功刷新的年份数量
     */
    public int refreshHolidayData(int... years) {
        if (holidayApiClient == null) {
            log.warn("节假日远程客户端未初始化，跳过刷新");
            return 0;
        }
        return holidayApiClient.refresh(years);
    }

    /**
     * 补缺当前及次年的节假日数据
     *
     * <p>仅当缓存缺失时才从远程 API 获取（不强制刷新）。
     * 由每日凌晨定时任务调用，作为启动预加载失败的兜底，避免每天重复请求第三方 API。</p>
     *
     * @return 本次补缺成功的年份数量
     */
    public int ensureHolidayDataAvailable() {
        if (holidayApiClient == null) {
            log.warn("节假日远程客户端未初始化，跳过补缺");
            return 0;
        }
        int success = 0;
        int currentYear = LocalDate.now().getYear();
        if (holidayApiClient.getYearData(currentYear) != null) {
            success++;
        }
        if (holidayApiClient.getYearData(currentYear + 1) != null) {
            success++;
        }
        return success;
    }

    // ==================== 美股交易时段判断 ====================

    /** 美股东部时区 */
    private static final ZoneId US_EASTERN = ZoneId.of("America/New_York");

    /**
     * 美股交易时段枚举
     *
     * <p>纳斯达克 23/5 连续交易时段（SEC 已批准，2026 年实施，东部时间）：</p>
     * <ul>
     *   <li>夜盘：21:00-次日 4:00 ET（周日晚开启，周一至周四晚延续，周五/周六晚无夜盘）</li>
     *   <li>盘前：4:00-9:30 ET</li>
     *   <li>盘中：9:30-16:00 ET</li>
     *   <li>盘后：16:00-20:00 ET</li>
     *   <li>休市：20:00-21:00 ET 交易间歇、20:00 后周五晚、周六全天、周日 21:00 前</li>
     * </ul>
     */
    public enum UsSession {
        /** 夜盘交易 21:00-次日4:00 ET（周日至周四晚） */
        NIGHT("夜盘"),
        /** 盘前交易 4:00-9:30 ET */
        PRE_MARKET("盘前"),
        /** 盘中交易 9:30-16:00 ET */
        REGULAR("盘中"),
        /** 盘后交易 16:00-20:00 ET */
        AFTER_HOURS("盘后"),
        /** 休市 */
        CLOSED("休市");

        private final String label;

        UsSession(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    /**
     * 获取当前美股交易时段
     *
     * <p>纳斯达克 23/5 连续交易时段（东部时间）：</p>
     * <ul>
     *   <li>夜盘：21:00-次日 4:00 ET（周日晚开启，周一至周四晚延续，周五/周六晚无夜盘）</li>
     *   <li>盘前：4:00-9:30 ET</li>
     *   <li>盘中：9:30-16:00 ET</li>
     *   <li>盘后：16:00-20:00 ET</li>
     *   <li>休市：20:00-21:00 ET 交易间歇、20:00 后周五晚、周六全天、周日 21:00 前</li>
     * </ul>
     *
     * @return 当前美股交易时段枚举值
     */
    public UsSession getUsSession() {
        ZonedDateTime now = ZonedDateTime.now(US_EASTERN);
        DayOfWeek dayOfWeek = now.getDayOfWeek();

        // 美股节假日休市（含夜盘）
        if (isUsHoliday(now.toLocalDate())) {
            return UsSession.CLOSED;
        }

        LocalTime time = now.toLocalTime();
        int timeNum = time.getHour() * 100 + time.getMinute();

        // 周六全天休市
        if (dayOfWeek == DayOfWeek.SATURDAY) {
            return UsSession.CLOSED;
        }

        // 周日：21:00-24:00 开启本周夜盘，其余休市
        if (dayOfWeek == DayOfWeek.SUNDAY) {
            return timeNum >= 2100 ? UsSession.NIGHT : UsSession.CLOSED;
        }

        // 周五：20:00 后休市（周五/周六晚无夜盘）
        if (dayOfWeek == DayOfWeek.FRIDAY && timeNum >= 2000) {
            return UsSession.CLOSED;
        }

        // 夜盘时段：周一至周五 0:00-4:00（延续前一日夜盘），周一至周四 21:00-24:00
        boolean isNight = timeNum < 400 || (dayOfWeek != DayOfWeek.FRIDAY && timeNum >= 2100);
        if (isNight) {
            return UsSession.NIGHT;
        }

        // 盘前：4:00-9:30 ET
        if (timeNum >= 400 && timeNum < 930) {
            return UsSession.PRE_MARKET;
        }
        // 盘中：9:30-16:00 ET
        if (timeNum >= 930 && timeNum < 1600) {
            return UsSession.REGULAR;
        }
        // 盘后：16:00-20:00 ET
        if (timeNum >= 1600 && timeNum < 2000) {
            return UsSession.AFTER_HOURS;
        }
        // 20:00-21:00 ET 交易间歇休市
        return UsSession.CLOSED;
    }

    /**
     * 判断当前是否处于美股盘前时段（4:00-9:30 ET）
     *
     * @return true 表示当前处于美股盘前时段
     */
    public boolean isUsPreMarketWindow() {
        return getUsSession() == UsSession.PRE_MARKET;
    }

    /**
     * 判断当前是否处于美股盘中时段（9:30-16:00 ET）
     *
     * @return true 表示当前处于美股盘中时段
     */
    public boolean isUsRegularSessionWindow() {
        return getUsSession() == UsSession.REGULAR;
    }

    /**
     * 判断当前是否处于美股盘后时段（16:00-20:00 ET）
     *
     * @return true 表示当前处于美股盘后时段
     */
    public boolean isUsAfterHoursWindow() {
        return getUsSession() == UsSession.AFTER_HOURS;
    }

    /**
     * 判断当前美股是否处于交易状态（夜盘/盘前/盘中/盘后任意时段）
     *
     * @return true 表示美股当前有交易活动
     */
    public boolean isUsMarketActive() {
        UsSession session = getUsSession();
        return session == UsSession.NIGHT
                || session == UsSession.PRE_MARKET
                || session == UsSession.REGULAR
                || session == UsSession.AFTER_HOURS;
    }

    /**
     * 判断是否为美股节假日（纽交所休市日）
     *
     * <p>包含2025-2026年美股主要节假日：</p>
     * <ul>
     *   <li>元旦 New Year's Day</li>
     *   <li>马丁·路德·金日 MLK Day (1月第三个周一)</li>
     *   <li>总统日 Presidents' Day (2月第三个周一)</li>
     *   <li>耶稣受难日 Good Friday</li>
     *   <li>阵亡将士纪念日 Memorial Day (5月最后一个周一)</li>
     *   <li>六月节 Juneteenth (6月19日)</li>
     *   <li>独立日 Independence Day (7月4日)</li>
     *   <li>劳动节 Labor Day (9月第一个周一)</li>
     *   <li>感恩节 Thanksgiving (11月第四个周四)</li>
     *   <li>圣诞节 Christmas (12月25日)</li>
     * </ul>
     *
     * @param date 东部时间日期
     * @return true 表示是美股节假日
     */
    private boolean isUsHoliday(LocalDate date) {
        int month = date.getMonthValue();
        int day = date.getDayOfMonth();
        int year = date.getYear();

        // 固定日期节假日
        if (month == 1 && day == 1) return true;   // 元旦
        if (month == 6 && day == 19) return true;   // 六月节
        if (month == 7 && day == 4) return true;    // 独立日
        if (month == 12 && day == 25) return true;  // 圣诞节

        // 元旦和圣诞节如果落在周末，会提前或延后一天
        if (month == 12 && day == 24 && date.getDayOfWeek() == DayOfWeek.FRIDAY) return true;
        if (month == 12 && day == 26 && date.getDayOfWeek() == DayOfWeek.MONDAY) return true;
        if (month == 1 && day == 2 && date.getDayOfWeek() == DayOfWeek.MONDAY) return true;
        if (month == 12 && day == 31 && date.getDayOfWeek() == DayOfWeek.FRIDAY) return true;

        // 独立日如果落在周末
        if (month == 7 && day == 3 && date.getDayOfWeek() == DayOfWeek.FRIDAY) return true;
        if (month == 7 && day == 5 && date.getDayOfWeek() == DayOfWeek.MONDAY) return true;

        // 浮动日期节假日（按年份硬编码）
        if (year == 2025) {
            if (month == 1 && day == 20) return true;   // MLK Day
            if (month == 2 && day == 17) return true;   // Presidents' Day
            if (month == 4 && day == 18) return true;   // Good Friday
            if (month == 5 && day == 26) return true;   // Memorial Day
            if (month == 9 && day == 1) return true;    // Labor Day
            if (month == 11 && day == 27) return true;  // Thanksgiving
        } else if (year == 2026) {
            if (month == 1 && day == 19) return true;   // MLK Day
            if (month == 2 && day == 16) return true;   // Presidents' Day
            if (month == 4 && day == 3) return true;    // Good Friday
            if (month == 5 && day == 25) return true;   // Memorial Day
            if (month == 9 && day == 7) return true;    // Labor Day
            if (month == 11 && day == 26) return true;  // Thanksgiving
        } else if (year == 2027) {
            if (month == 1 && day == 18) return true;   // MLK Day
            if (month == 2 && day == 15) return true;   // Presidents' Day
            if (month == 3 && day == 26) return true;   // Good Friday
            if (month == 5 && day == 31) return true;   // Memorial Day
            if (month == 9 && day == 6) return true;    // Labor Day
            if (month == 11 && day == 25) return true;  // Thanksgiving
        }

        return false;
    }
}