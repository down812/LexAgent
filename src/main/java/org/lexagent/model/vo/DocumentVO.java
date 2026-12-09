package org.lexagent.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;
import java.util.List;

/**
 * 法律文书 VO（V3.0）
 * 详情/列表/编辑器回显统一载体
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "法律文书")
public class DocumentVO {

    @Schema(description = "文书ID")
    private Long id;

    @Schema(description = "文书标题")
    private String title;

    @Schema(description = "文书类型编码")
    private String documentType;

    @Schema(description = "文书类型中文名")
    private String documentName;

    @Schema(description = "文书状态(GENERATING/NEEDS_INFO/REVIEWING/DRAFT/CONFIRMED/ARCHIVED/FAILED)")
    private String status;

    @Schema(description = "审核状态(PENDING/PASSED/RISK_EXISTS/FAILED)")
    private String reviewStatus;

    @Schema(description = "当前版本号")
    private Integer currentVersion;

    @Schema(description = "文书内容（Tiptap JSON 字符串）")
    private String contentJson;

    @Schema(description = "待补充字段列表")
    private List<MissingFieldVO> missingFields;

    @Schema(description = "来源信息（原始 JSON）")
    private String sourceInfo;

    @Schema(description = "关联案件ID")
    private Long caseId;

    @Schema(description = "来源会话ID")
    private Long conversationId;

    @Schema(description = "创建时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;

    @Schema(description = "更新时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updatedAt;
}
