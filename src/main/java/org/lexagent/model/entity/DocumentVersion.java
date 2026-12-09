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
 * 文书版本表实体（V3.0）
 * 对应 document_versions 表
 * 记录每次 AI 生成 / AI 修改 / 用户保存 / 版本恢复的完整内容
 * 自动保存只更新主表工作草稿，不创建版本记录
 */
@TableName(value = "document_versions")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocumentVersion implements Serializable {

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;

    @Schema(description = "版本记录ID")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "文书ID")
    @TableField(value = "document_id")
    private Long documentId;

    @Schema(description = "版本号")
    @TableField(value = "version_no")
    private Integer versionNo;

    @Schema(description = "该版本完整内容(Tiptap JSON)")
    @TableField(value = "content_json")
    private String contentJson;

    @Schema(description = "修改类型(AI_GENERATE/AI_MODIFY/USER_EDIT/USER_CONFIRM/RESTORE)")
    @TableField(value = "change_type")
    private String changeType;

    @Schema(description = "修改摘要")
    @TableField(value = "change_summary")
    private String changeSummary;

    @Schema(description = "对应审核结果(JSON)")
    @TableField(value = "review_result")
    private String reviewResult;

    @Schema(description = "操作用户ID")
    @TableField(value = "created_by")
    private Long createdBy;

    @Schema(description = "创建时间")
    @TableField(value = "created_at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;
}
