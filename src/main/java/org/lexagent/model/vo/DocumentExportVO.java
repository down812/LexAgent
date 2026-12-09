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
 * 文书导出结果 VO（V3.0）
 * file_path 不暴露给前端，下载统一走 /document/export/{id}/download 权限接口（验收 21.5.8）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "文书导出结果")
public class DocumentExportVO {

    @Schema(description = "导出记录ID（下载凭证）")
    private Long exportId;

    @Schema(description = "文书ID")
    private Long documentId;

    @Schema(description = "导出类型(DOCX/PDF)")
    private String exportType;

    @Schema(description = "文件名称")
    private String fileName;

    @Schema(description = "文件大小(字节)")
    private Long fileSize;

    @Schema(description = "文书版本号")
    private Integer versionNo;

    @Schema(description = "内容中【待补充】占位符数量（导出前提示用，验收 21.5.7）")
    private Integer placeholderCount;

    @Schema(description = "导出时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;
}
