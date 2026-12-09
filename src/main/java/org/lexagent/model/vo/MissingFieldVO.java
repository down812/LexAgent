package org.lexagent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文书待补充字段 VO（V3.0）
 * 信息完整性检查的追问条目：前端据此渲染补充表单/提示
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "文书待补充字段")
public class MissingFieldVO {

    @Schema(description = "字段key（如 applicant.name）")
    private String key;

    @Schema(description = "字段中文名")
    private String label;

    @Schema(description = "必填级别(REQUIRED必须补充/RECOMMENDED建议补充/OPTIONAL可选)")
    private String requiredLevel;

    @Schema(description = "向用户展示的追问问题")
    private String question;

    @Schema(description = "所属章节编码")
    private String section;
}
