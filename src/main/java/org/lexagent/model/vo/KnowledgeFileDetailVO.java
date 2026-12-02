package org.lexagent.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Date;

/**
 * 知识库文件处理详情 VO（V2.0 KB-002 文件解析详情）
 * 10.3：文件基本信息、文档解析状态、OCR 状态、法律结构化状态、Chunk 数量、向量化状态、处理耗时、错误信息
 */
@Data
@Schema(description = "知识库文件处理详情")
public class KnowledgeFileDetailVO {

    // ===================== 文件基本信息 =====================

    @Schema(description = "文件ID")
    private Long id;

    @Schema(description = "所属知识库ID")
    private Long datasetId;

    @Schema(description = "所属知识库名称")
    private String datasetName;

    @Schema(description = "文件名")
    private String fileName;

    @Schema(description = "文件类型(PDF/DOCX/TXT/MD/IMAGE)")
    private String fileType;

    @Schema(description = "存储路径")
    private String filePath;

    // ===================== 处理状态 =====================

    @Schema(description = "总处理状态(WAITING/PROCESSING/SUCCESS/FAILED)")
    private String status;

    @Schema(description = "OCR阶段状态(NOT_APPLICABLE/PROCESSING/SUCCESS/FAILED)")
    private String ocrStatus;

    @Schema(description = "文档解析阶段状态")
    private String parseStatus;

    @Schema(description = "法律结构化阶段状态")
    private String structureStatus;

    @Schema(description = "向量化阶段状态")
    private String vectorStatus;

    // ===================== 结果指标 =====================

    @Schema(description = "切分Chunk数量")
    private Integer chunkCount;

    @Schema(description = "最近一次处理耗时(毫秒)")
    private Long durationMs;

    @Schema(description = "重试次数")
    private Integer retryCount;

    @Schema(description = "失败原因")
    private String errorMsg;

    @Schema(description = "上传时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date uploadTime;

    @Schema(description = "处理完成时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date processTime;
}
