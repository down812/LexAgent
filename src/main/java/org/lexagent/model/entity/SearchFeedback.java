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
 * 检索相关性评价实体（V2.0 KB-004）
 * 对应 search_feedback 表：管理员对检索测试结果做相关性人工评价
 */
@TableName(value = "search_feedback")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchFeedback implements Serializable {

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;

    @Schema(description = "主键ID")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "评价用户ID")
    @TableField(value = "user_id")
    private Long userId;

    @Schema(description = "检索查询语句")
    @TableField(value = "query_text")
    private String queryText;

    @Schema(description = "法律名称")
    @TableField(value = "law_name")
    private String lawName;

    @Schema(description = "条款编号")
    @TableField(value = "article_no")
    private String articleNo;

    @Schema(description = "相关性评价(1相关/0不相关)")
    @TableField(value = "rating")
    private Integer rating;

    @Schema(description = "评价时间")
    @TableField(value = "created_at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;
}
