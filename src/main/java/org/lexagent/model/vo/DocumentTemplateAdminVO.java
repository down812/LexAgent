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
 * 管理端文书模板 VO（V3.0）
 * 类型字典 + 最新启用模板联查结果；前端可视化章节编辑器的数据源
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "管理端文书模板")
public class DocumentTemplateAdminVO {

    @Schema(description = "类型编码")
    private String documentType;

    @Schema(description = "类型中文名")
    private String typeName;

    @Schema(description = "意图识别关键词（逗号分隔）")
    private String intentKeywords;

    @Schema(description = "类型说明")
    private String description;

    @Schema(description = "排序")
    private Integer sort;

    @Schema(description = "是否启用(0停用/1启用)")
    private Integer enabled;

    @Schema(description = "是否内置类型(0自定义/1内置)")
    private Integer builtin;

    @Schema(description = "最新启用模板版本")
    private Integer templateVersion;

    @Schema(description = "模板章节结构 JSON")
    private String templateJson;

    @Schema(description = "字段定义与校验规则 JSON")
    private String fieldSchema;

    @Schema(description = "字典创建时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date typeCreatedAt;
}
