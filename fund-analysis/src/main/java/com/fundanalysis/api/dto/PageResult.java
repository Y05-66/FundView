package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 分页查询结果包装类
 * <p>
 * 用于统一封装所有分页查询接口的返回数据。
 * 采用 Lombok {@code @Data} + {@code @Builder} 注解自动生成 getter/setter 和构建器模式，
 * 配合 {@code @Schema} 注解支持 Swagger/Knife4j API 文档自动生成。
 * </p>
 * <p>
 * 使用方式：通过 {@code PageResult.builder().records(...).total(...).build()} 创建实例。
 * 典型使用场景包括基金列表分页查询、排行榜分页、用户自选基金分页等。
 * </p>
 * <p>
 * 响应结构示例：
 * <pre>
 * {
 *   "records": [ ... ],
 *   "total": 100,
 *   "page": 1,
 *   "size": 20,
 *   "pages": 5
 * }
 * </pre>
 * </p>
 *
 * @param <T> 分页记录的数据类型，例如 Fund、FundNav 等领域模型
 */
@Data
@Builder
@Schema(description = "分页结果")
public class PageResult<T> {

    /** 当前页的数据列表 */
    @Schema(description = "数据列表")
    private List<T> records;

    /** 满足查询条件的总记录数，用于前端计算总页数 */
    @Schema(description = "总记录数")
    private long total;

    /** 当前页码（从 1 开始） */
    @Schema(description = "当前页码")
    private int page;

    /** 每页显示的记录数（页面大小） */
    @Schema(description = "每页大小")
    private int size;

    /** 总页数，可通过 total 和 size 计算得出：ceil(total / size) */
    @Schema(description = "总页数")
    private int pages;
}
