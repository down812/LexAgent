package org.lexagent.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 管理端文书模板保存 DTO（V3.0 管理员自定义模板）
 * 类型字典 + 模板一体保存；templateJson/fieldSchema 为 JSON 字符串，
 * 保存前由服务端做结构校验
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "管理端文书模板保存请求")
public class DocumentTemplateAdminDTO {

    @Schema(description = "类型编码（全局唯一，创建后不可修改；大写字母+下划线）")
    private String documentType;

    @Schema(description = "类型中文名")
    private String typeName;

    @Schema(description = "意图识别关键词（逗号分隔）")
    private String intentKeywords;

    @Schema(description = "类型说明（注入 LLM 意图提示词）")
    private String description;

    @Schema(description = "排序（越小越靠前）")
    private Integer sort;

    @Schema(description = "模板章节结构 JSON（template_json）")
    private String templateJson;

    @Schema(description = "字段定义与校验规则 JSON（field_schema）")
    private String fieldSchema;
}
