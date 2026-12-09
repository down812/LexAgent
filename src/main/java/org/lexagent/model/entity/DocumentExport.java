package org.lexagent.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Date;

/**
 * 文书导出记录表实体（V3.0）
 * 对应 document_exports 表
 * 追踪 DOCX/PDF 文件生成情况，下载经权限控制的接口完成，file_path 不暴露给前端
 */
@TableName(value = "document_exports")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocumentExport implements Serializable {

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;

    @Schema(description = "导出记录ID")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "文书ID")
    @TableField(value = "document_id")
    private Long documentId;

    @Schema(description = "导出的版本号")
    @TableField(value = "version_no")
    private Integer versionNo;

    @Schema(description = "导出类型(DOCX/PDF)")
    @TableField(value = "export_type")
    private String exportType;

    @Schema(description = "文件名称")
    @TableField(value = "file_name")
    private String fileName;

    @Schema(description = "服务端文件存储路径(不暴露给前端)")
    @TableField(value = "file_path")
    private String filePath;

    @Schema(description = "文件大小(字节)")
    @TableField(value = "file_size")
    private Long fileSize;

    @Schema(description = "导出状态(SUCCESS/FAILED)")
    @TableField(value = "export_status")
    private String exportStatus;

    @Schema(description = "失败原因")
    @TableField(value = "error_msg")
    private String errorMsg;

    @Schema(description = "导出时间")
    @TableField(value = "created_at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;
}
