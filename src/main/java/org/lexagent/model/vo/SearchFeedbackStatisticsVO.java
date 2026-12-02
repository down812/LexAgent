package org.lexagent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 检索相关性评价统计 VO（KB-004 检索结果命中情况统计）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "检索评价统计")
public class SearchFeedbackStatisticsVO {

    @Schema(description = "评价总数")
    private Long totalCount;

    @Schema(description = "评价为相关的数量")
    private Long relevantCount;

    @Schema(description = "评价为不相关的数量")
    private Long irrelevantCount;

    @Schema(description = "相关率(0-100整数)")
    private Integer relevanceRate;
}
