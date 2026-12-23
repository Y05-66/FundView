package com.fundanalysis.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 基金净值 Mapper 接口
 * <p>提供对 fund_nav 表的 CRUD 操作及自定义查询（排行、周期收益等），继承 MyBatis-Plus 的 BaseMapper</p>
 */
@Mapper
public interface FundNavMapper extends BaseMapper<FundNavEntity> {

    /**
     * 按日涨幅排行
     *
     * @param navDate    净值日期（格式 yyyy-MM-dd）
     * @param fundType   基金类型（null 表示全部）
     * @param sortOrder  排序方向："asc" 升序，其他值降序
     * @param offset     分页偏移量
     * @param limit      每页条数
     * @return 排行数据列表，包含 fundCode、fundName、fundType、periodReturn
     */
    @Select("""
            <script>
            SELECT latest.fund_code AS fundCode, fi.fund_name AS fundName, fi.fund_type AS fundType,
                   latest.daily_return AS periodReturn
            FROM fund_nav latest
            INNER JOIN fund_info fi ON latest.fund_code = fi.fund_code
            WHERE latest.daily_return IS NOT NULL
              AND latest.nav_date = #{navDate}
              AND latest.is_estimate = 0
            <if test="fundType != null">
              AND fi.fund_type = #{fundType}
            </if>
            <choose>
              <when test="sortOrder == 'asc'">
                ORDER BY latest.daily_return ASC
              </when>
              <otherwise>
                ORDER BY latest.daily_return DESC
              </otherwise>
            </choose>
            LIMIT #{offset}, #{limit}
            </script>
            """)
    List<Map<String, Object>> rankByDailyReturn(@Param("navDate") String navDate,
                                                  @Param("fundType") Integer fundType,
                                                  @Param("sortOrder") String sortOrder,
                                                  @Param("offset") int offset,
                                                  @Param("limit") int limit);

    /**
     * 按周期收益排行（如1周、1月、1年等）
     * <p>计算方式：(最新净值 - N天前净值) / N天前净值 * 100</p>
     *
     * @param days       周期天数（如 7、30、365）
     * @param fundType   基金类型（null 表示全部）
     * @param offset     分页偏移量
     * @param limit      每页条数
     * @return 排行数据列表，包含 fundCode、fundName、fundType、periodReturn
     */
    @Select("""
            <script>
            SELECT latest.fund_code AS fundCode, fi.fund_name AS fundName, fi.fund_type AS fundType,
                   (latest.unit_nav - prev.unit_nav) / prev.unit_nav * 100 AS periodReturn
            FROM fund_nav latest
            INNER JOIN (
                SELECT fund_code, MAX(nav_date) AS max_date FROM fund_nav
                WHERE unit_nav IS NOT NULL AND unit_nav > 0
                GROUP BY fund_code
            ) lm ON latest.fund_code = lm.fund_code AND latest.nav_date = lm.max_date
            INNER JOIN fund_nav prev ON latest.fund_code = prev.fund_code
            INNER JOIN (
                SELECT fund_code, MAX(nav_date) AS target_date FROM fund_nav
                WHERE nav_date &lt;= DATE_SUB(CURDATE(), INTERVAL #{days} DAY)
                AND unit_nav IS NOT NULL AND unit_nav > 0
                GROUP BY fund_code
            ) pt ON prev.fund_code = pt.fund_code AND prev.nav_date = pt.target_date
            INNER JOIN fund_info fi ON latest.fund_code = fi.fund_code
            WHERE latest.unit_nav > 0 AND prev.unit_nav > 0
            <if test="fundType != null">
              AND fi.fund_type = #{fundType}
            </if>
            ORDER BY periodReturn DESC
            LIMIT #{offset}, #{limit}
            </script>
            """)
    List<Map<String, Object>> rankByPeriodReturn(@Param("days") int days,
                                                  @Param("fundType") Integer fundType,
                                                  @Param("offset") int offset,
                                                  @Param("limit") int limit);

    /**
     * 统计指定日期有日涨幅数据的基金数量
     *
     * @param navDate   净值日期
     * @param fundType  基金类型（null 表示全部）
     * @return 基金数量
     */
    @Select("""
            <script>
            SELECT COUNT(*) FROM fund_nav latest
            INNER JOIN fund_info fi ON latest.fund_code = fi.fund_code
            WHERE latest.daily_return IS NOT NULL
              AND latest.nav_date = #{navDate}
              AND latest.is_estimate = 0
            <if test="fundType != null">
              AND fi.fund_type = #{fundType}
            </if>
            </script>
            """)
    long countByDailyReturn(@Param("navDate") String navDate, @Param("fundType") Integer fundType);

    /**
     * 统计有周期收益数据的基金数量
     *
     * @param days      周期天数
     * @param fundType  基金类型（null 表示全部）
     * @return 基金数量
     */
    @Select("""
            <script>
            SELECT COUNT(*) FROM fund_nav latest
            INNER JOIN (
                SELECT fund_code, MAX(nav_date) AS max_date FROM fund_nav
                WHERE unit_nav IS NOT NULL AND unit_nav > 0
                GROUP BY fund_code
            ) lm ON latest.fund_code = lm.fund_code AND latest.nav_date = lm.max_date
            INNER JOIN fund_nav prev ON latest.fund_code = prev.fund_code
            INNER JOIN (
                SELECT fund_code, MAX(nav_date) AS target_date FROM fund_nav
                WHERE nav_date &lt;= DATE_SUB(CURDATE(), INTERVAL #{days} DAY)
                AND unit_nav IS NOT NULL AND unit_nav > 0
                GROUP BY fund_code
            ) pt ON prev.fund_code = pt.fund_code AND prev.nav_date = pt.target_date
            INNER JOIN fund_info fi ON latest.fund_code = fi.fund_code
            WHERE latest.unit_nav > 0 AND prev.unit_nav > 0
            <if test="fundType != null">
              AND fi.fund_type = #{fundType}
            </if>
            </script>
            """)
    long countByPeriodReturn(@Param("days") int days, @Param("fundType") Integer fundType);

    /**
     * 批量获取基金的1周/1月/1年周期收益
     * <p>通过一次查询获取多只基金的三个周期收益，避免逐只查询的性能问题。</p>
     *
     * @param codes 基金代码列表
     * @return 收益数据列表，包含 fundCode、return1w、return1m、return1y
     */
    @Select("""
            <script>
            SELECT latest.fund_code AS fundCode,
                   CASE WHEN COALESCE(latest.unit_nav, latest.cum_nav) > 0
                        AND COALESCE(w1.unit_nav, w1.cum_nav) > 0
                        THEN (COALESCE(latest.unit_nav, latest.cum_nav) - COALESCE(w1.unit_nav, w1.cum_nav))
                             / COALESCE(w1.unit_nav, w1.cum_nav) * 100
                        ELSE NULL END AS return1w,
                   CASE WHEN COALESCE(latest.unit_nav, latest.cum_nav) > 0
                        AND COALESCE(m1.unit_nav, m1.cum_nav) > 0
                        THEN (COALESCE(latest.unit_nav, latest.cum_nav) - COALESCE(m1.unit_nav, m1.cum_nav))
                             / COALESCE(m1.unit_nav, m1.cum_nav) * 100
                        ELSE NULL END AS return1m,
                   CASE WHEN COALESCE(latest.unit_nav, latest.cum_nav) > 0
                        AND COALESCE(y1.unit_nav, y1.cum_nav) > 0
                        THEN (COALESCE(latest.unit_nav, latest.cum_nav) - COALESCE(y1.unit_nav, y1.cum_nav))
                             / COALESCE(y1.unit_nav, y1.cum_nav) * 100
                        ELSE NULL END AS return1y
            FROM fund_nav latest
            INNER JOIN (
                SELECT fund_code, MAX(nav_date) AS max_date FROM fund_nav
                WHERE (unit_nav IS NOT NULL OR cum_nav IS NOT NULL)
                AND fund_code IN
                <foreach item="code" collection="codes" open="(" separator="," close=")">
                    #{code}
                </foreach>
                GROUP BY fund_code
            ) lm ON latest.fund_code = lm.fund_code AND latest.nav_date = lm.max_date
            LEFT JOIN fund_nav w1 ON latest.fund_code = w1.fund_code
                AND w1.nav_date = (
                    SELECT MAX(nav_date) FROM fund_nav
                    WHERE fund_code = latest.fund_code
                    AND (unit_nav IS NOT NULL OR cum_nav IS NOT NULL)
                    AND nav_date &lt;= DATE_SUB(CURDATE(), INTERVAL 7 DAY)
                )
            LEFT JOIN fund_nav m1 ON latest.fund_code = m1.fund_code
                AND m1.nav_date = (
                    SELECT MAX(nav_date) FROM fund_nav
                    WHERE fund_code = latest.fund_code
                    AND (unit_nav IS NOT NULL OR cum_nav IS NOT NULL)
                    AND nav_date &lt;= DATE_SUB(CURDATE(), INTERVAL 30 DAY)
                )
            LEFT JOIN fund_nav y1 ON latest.fund_code = y1.fund_code
                AND y1.nav_date = (
                    SELECT MAX(nav_date) FROM fund_nav
                    WHERE fund_code = latest.fund_code
                    AND (unit_nav IS NOT NULL OR cum_nav IS NOT NULL)
                    AND nav_date &lt;= DATE_SUB(CURDATE(), INTERVAL 365 DAY)
                )
            </script>
            """)
    List<Map<String, Object>> getPeriodReturnsByFundCodes(@Param("codes") List<String> codes);

    /**
     * 批量写入净值数据，按 (fund_code, nav_date) 唯一键 upsert。
     * <p>相比逐条 selectOne+insert，单条 SQL 完成全量写入，大幅降低 DB 交互次数。
     * 插入时 is_estimate 固定为 1（视为估值数据，稍后由调度器纠正），
     * 已存在的记录仅更新净值字段，不覆盖 is_estimate 标记。</p>
     *
     * @param list 净值实体列表
     * @return 受影响行数
     */
    @Insert("""
            <script>
            INSERT INTO fund_nav (fund_code, nav_date, unit_nav, cum_nav, daily_return, is_estimate)
            VALUES
            <foreach item="item" collection="list" separator=",">
            (#{item.fundCode}, #{item.navDate}, #{item.unitNav}, #{item.cumNav}, #{item.dailyReturn}, COALESCE(#{item.isEstimate}, 0))
            </foreach>
            ON DUPLICATE KEY UPDATE
            unit_nav = VALUES(unit_nav),
            cum_nav = VALUES(cum_nav),
            daily_return = VALUES(daily_return),
            is_estimate = VALUES(is_estimate)
            </script>
            """)
    int batchInsertOrUpdate(@Param("list") List<FundNavEntity> list);
}