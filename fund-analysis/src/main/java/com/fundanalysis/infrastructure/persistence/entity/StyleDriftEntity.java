package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 风格漂移检测持久化实体类，对应数据库表 style_drift。
 * <p>
 * 记录基金的风格漂移检测结果，用于追踪基金投资风格是否发生显著变化。
 * 风格漂移是指基金的实际持仓风格与名义风格不一致的现象，
 * 可能源于基金经理变更、市场环境变化或投资策略调整。
 * </p>
 * <p>
 * 对应数据库表结构：
 * <ul>
 *   <li>id —— 主键，自增</li>
 *   <li>fund_code —— 基金代码</li>
 *   <li>detect_date —— 检测日期</li>
 *   <li>drift_index —— 漂移指数(0-1)，值越大漂移越严重</li>
 *   <li>style_before —— 漂移前风格</li>
 *   <li>style_after —— 漂移后风格</li>
 *   <li>drift_direction —— 漂移方向描述</li>
 *   <li>analysis_text —— 漂移分析文本</li>
 *   <li>created_at —— 记录创建时间（自动填充）</li>
 * </ul>
 * </p>
 */
@Data
@TableName("style_drift")
public class StyleDriftEntity {

    /** 主键ID，数据库自增生成 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 基金代码，6位数字 */
    private String fundCode;

    /** 检测日期 */
    private LocalDate detectDate;

    /** 漂移指数(0-1)，值越大表示风格漂移越严重 */
    private BigDecimal driftIndex;

    /** 漂移前风格，如"大盘价值"、"中盘成长"等 */
    private String styleBefore;

    /** 漂移后风格，如"大盘价值"、"中盘成长"等 */
    private String styleAfter;

    /** 漂移方向描述，如"大盘→小盘"、"价值→成长"等 */
    private String driftDirection;

    /** 漂移分析文本，详细描述漂移原因和影响 */
    private String analysisText;

    /** 记录创建时间，由 MyBatis-Plus 在插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
