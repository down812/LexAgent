package org.lexagent.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 模板使用统计 VO（V3.0）
 * 按文书类型聚合 legal_documents 生成数据
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "模板使用统计")
public class DocumentTemplateStatsVO {

    @Schema(description = "类型编码")
    private String documentType;

    @Schema(description = "类型中文名")
    private String typeName;

    @Schema(description = "是否启用")
    private Integer enabled;

    @Schema(description = "文书总数")
    private Integer docCount;

    @Schema(description = "近30天新增文书数")
    private Integer last30Count;

    @Schema(description = "已确认文书数")
    private Integer confirmedCount;

    @Schema(description = "审核通过率(0-100整数)")
    private Integer reviewPassRate;

    @Schema(description = "最近一次生成时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date lastGeneratedAt;
}
