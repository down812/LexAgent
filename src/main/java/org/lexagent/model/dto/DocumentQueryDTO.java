package org.lexagent.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文书分页查询 DTO（V3.0）
 * 文书归属于当前登录用户（数据隔离），查询条件自动限定 user_id
 */
@Data
@Schema(description = "文书分页查询条件")
public class DocumentQueryDTO {

    @Schema(description = "文书标题（模糊查询）")
    private String keyword;

    @Schema(description = "文书类型编码（精确筛选）")
    private String documentType;

    @Schema(description = "文书状态筛选（NEEDS_INFO/DRAFT/CONFIRMED/ARCHIVED）")
    private String status;

    @Schema(description = "关联案件ID（筛选某案件的文书）")
    private Long caseId;
}
