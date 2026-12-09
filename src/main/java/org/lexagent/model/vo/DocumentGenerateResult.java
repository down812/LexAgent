package org.lexagent.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;
import java.util.List;

/**
 * 文书生成编排结果 VO（V3.0）
 * 同时作为 document_card SSE 事件的数据载体：
 * - status=NOT_DOCUMENT：普通咨询，未生成文书
 * - status=NEEDS_INFO：存在必填缺失，missingFields 为追问清单，未创建文书
 * - status=DRAFT：文书已生成并落库，documentId 可打开编辑器
 * - status=FAILED：生成失败
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "文书生成编排结果")
public class DocumentGenerateResult {

    @Schema(description = "结果状态(NOT_DOCUMENT/NEEDS_INFO/DRAFT/FAILED)")
    private String status;

    @Schema(description = "结果说明")
    private String message;

    @Schema(description = "文书ID（已落库时返回）")
    private Long documentId;

    @Schema(description = "文书类型编码")
    private String documentType;

    @Schema(description = "文书类型中文名")
    private String documentName;

    @Schema(description = "文书标题")
    private String title;

    @Schema(description = "当前版本号")
    private Integer currentVersion;

    @Schema(description = "审核是否通过")
    private Boolean reviewPassed;

    @Schema(description = "审核可信度(0-100)")
    private Integer confidenceScore;

    @Schema(description = "审核意见")
    private String reviewComment;

    @Schema(description = "待补充字段清单（NEEDS_INFO 时返回）")
    private List<MissingFieldVO> missingFields;

    @Schema(description = "创建时间（已落库时返回）")
    private Date createdAt;
}
