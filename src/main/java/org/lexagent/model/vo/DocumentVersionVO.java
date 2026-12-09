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
 * 文书版本 VO（V3.0）
 * 列表不携带 contentJson（体积大），详情接口返回
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "文书版本")
public class DocumentVersionVO {

    @Schema(description = "版本号")
    private Integer versionNo;

    @Schema(description = "变更类型(AI_GENERATE/AI_MODIFY/USER_EDIT/USER_CONFIRM/RESTORE)")
    private String changeType;

    @Schema(description = "变更摘要")
    private String changeSummary;

    @Schema(description = "创建时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;

    @Schema(description = "文书内容（仅版本详情返回，Tiptap JSON 字符串）")
    private String contentJson;

    @Schema(description = "审核结果（原始 JSON，仅详情返回）")
    private String reviewResult;
}
