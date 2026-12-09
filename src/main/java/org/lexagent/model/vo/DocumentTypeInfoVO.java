package org.lexagent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 文书类型概要 VO（前端意图路由用）
 * 前端按 intentKeywords 做关键词预路由，与后端 DocumentIntentService 规则同源，
 * 管理员新增类型后前端路由立即生效，无需改前端代码
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "文书类型概要（意图路由用）")
public class DocumentTypeInfoVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "类型编码，如 LAWYER_LETTER")
    private String typeCode;

    @Schema(description = "类型名称，如 律师函")
    private String typeName;

    @Schema(description = "意图识别关键词，逗号分隔")
    private String intentKeywords;
}
