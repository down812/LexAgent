package org.lexagent.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 检索相关性评价 DTO（KB-004）
 */
@Data
@Schema(description = "检索相关性评价参数")
public class SearchFeedbackDTO {

    @Schema(description = "检索查询语句")
    @NotBlank(message = "检索查询语句不能为空")
    private String queryText;

    @Schema(description = "法律名称")
    private String lawName;

    @Schema(description = "条款编号")
    private String articleNo;

    @Schema(description = "相关性评价(1相关/0不相关)")
    @NotNull(message = "相关性评价不能为空")
    @Min(value = 0, message = "评价仅支持 0/1")
    @Max(value = 1, message = "评价仅支持 0/1")
    private Integer rating;
}
