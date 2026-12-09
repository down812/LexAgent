package org.lexagent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文书模板概要 VO（V3.0）
 * 前端文书类型选择/管理中心展示用，不暴露模板内部结构
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "文书模板概要")
public class DocumentTemplateVO {

    @Schema(description = "文书类型编码")
    private String documentType;

    @Schema(description = "文书类型中文名")
    private String documentName;

    @Schema(description = "模板名称")
    private String templateName;

    @Schema(description = "模板版本")
    private Integer templateVersion;
}
