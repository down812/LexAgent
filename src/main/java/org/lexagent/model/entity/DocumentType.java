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
 * 文书类型字典实体（V3.0 管理员自定义模板支持）
 * 对应 document_types 表：文书类型不再硬编码于枚举，
 * 意图识别规则关键词与 LLM 提示词均从本表动态加载
 */
@TableName(value = "document_types")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocumentType implements Serializable {

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;

    @Schema(description = "主键ID")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "类型编码（全局唯一，创建后不可修改）")
    @TableField(value = "type_code")
    private String typeCode;

    @Schema(description = "类型中文名")
    @TableField(value = "type_name")
    private String typeName;

    @Schema(description = "意图识别关键词（逗号分隔）")
    @TableField(value = "intent_keywords")
    private String intentKeywords;

    @Schema(description = "类型说明（注入 LLM 意图提示词）")
    @TableField(value = "description")
    private String description;

    @Schema(description = "是否启用(0停用/1启用)")
    @TableField(value = "enabled")
    private Integer enabled;

    @Schema(description = "排序（越小越靠前）")
    @TableField(value = "sort")
    private Integer sort;

    @Schema(description = "内置类型(0自定义/1内置)")
    @TableField(value = "builtin")
    private Integer builtin;

    @Schema(description = "创建时间")
    @TableField(value = "created_at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;

    @Schema(description = "更新时间")
    @TableField(value = "updated_at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updatedAt;
}
