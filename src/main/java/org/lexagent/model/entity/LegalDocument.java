package org.lexagent.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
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
 * 法律文书主表实体（V3.0）
 * 对应 legal_documents 表
 * 设计说明：
 * - content_json 保存当前工作内容（Tiptap JSON）
 * - review_status 与 status 分开维护
 * - case_id 允许为空，支持未建立案件的普通用户生成独立文书
 */
@TableName(value = "legal_documents")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LegalDocument implements Serializable {

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;

    @Schema(description = "文书ID")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "所属用户ID")
    @TableField(value = "user_id")
    private Long userId;

    @Schema(description = "关联案件ID(可为空)")
    @TableField(value = "case_id")
    private Long caseId;

    @Schema(description = "来源会话ID(可为空)")
    @TableField(value = "conversation_id")
    private Long conversationId;

    @Schema(description = "文书名称")
    @TableField(value = "title")
    private String title;

    @Schema(description = "文书类型编码")
    @TableField(value = "document_type")
    private String documentType;

    @Schema(description = "文书状态(GENERATING/NEEDS_INFO/REVIEWING/DRAFT/CONFIRMED/ARCHIVED/FAILED)")
    @TableField(value = "status")
    private String status;

    @Schema(description = "审核状态(PENDING/PASSED/RISK_EXISTS/FAILED)")
    @TableField(value = "review_status")
    private String reviewStatus;

    @Schema(description = "当前版本号")
    @TableField(value = "current_version")
    private Integer currentVersion;

    @Schema(description = "当前文书结构(Tiptap JSON)")
    @TableField(value = "content_json")
    private String contentJson;

    @Schema(description = "待补充字段列表(JSON数组)")
    @TableField(value = "missing_fields")
    private String missingFields;

    @Schema(description = "事实与法律依据来源信息(JSON)")
    @TableField(value = "source_info")
    private String sourceInfo;

    @Schema(description = "创建时间")
    @TableField(value = "created_at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;

    @Schema(description = "更新时间")
    @TableField(value = "updated_at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updatedAt;

    @Schema(description = "逻辑删除标记(0否/1是)")
    @TableField(value = "deleted")
    @TableLogic
    private Integer deleted;
}
