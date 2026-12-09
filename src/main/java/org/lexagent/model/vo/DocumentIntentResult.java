package org.lexagent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文书意图识别结果 VO（V3.0）
 * 规则初筛 + LLM 意图分类的统一输出
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "文书意图识别结果")
public class DocumentIntentResult {

    @Schema(description = "是否为文书生成意图")
    private Boolean matched;

    @Schema(description = "文书类型编码（matched=false 时为 null）")
    private String documentType;

    @Schema(description = "文书类型中文名")
    private String documentName;

    @Schema(description = "识别置信度(0-100)")
    private Integer confidence;

    @Schema(description = "识别理由")
    private String reason;

    @Schema(description = "识别方式(RULE规则命中/LLM模型识别)")
    private String by;
}
