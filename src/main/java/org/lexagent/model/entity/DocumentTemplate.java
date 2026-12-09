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
 * 文书模板表实体（V3.0）
 * 对应 document_templates 表
 * 模板结构与字段校验规则由服务端控制，不由模型临时生成
 */
@TableName(value = "document_templates")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocumentTemplate implements Serializable {

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;

    @Schema(description = "模板ID")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "文书类型编码")
    @TableField(value = "document_type")
    private String documentType;

    @Schema(description = "模板名称")
    @TableField(value = "template_name")
    private String templateName;

    @Schema(description = "模板章节结构定义(JSON)")
    @TableField(value = "template_json")
    private String templateJson;

    @Schema(description = "字段定义与校验规则(JSON)")
    @TableField(value = "field_schema")
    private String fieldSchema;

    @Schema(description = "模板版本")
    @TableField(value = "template_version")
    private Integer templateVersion;

    @Schema(description = "是否启用(0停用/1启用)")
    @TableField(value = "enabled")
    private Integer enabled;

    @Schema(description = "创建时间")
    @TableField(value = "created_at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;

    @Schema(description = "更新时间")
    @TableField(value = "updated_at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updatedAt;
}
