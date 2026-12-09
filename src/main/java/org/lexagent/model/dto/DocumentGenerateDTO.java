package org.lexagent.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文书生成请求 DTO（V3.0）
 * userId 由 Controller 在请求线程内从登录态读取后显式传入（SSE 异步线程无 ThreadLocal）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "文书生成请求")
public class DocumentGenerateDTO {

    @Schema(description = "用户ID（Controller 从登录态读取后传入）")
    private Long userId;

    @Schema(description = "用户本次输入（文书意图或补充说明）")
    private String userQuery;

    @Schema(description = "会话ID（可空）")
    private Long conversationId;

    @Schema(description = "关联案件ID（可空；提供时汇聚案件事实与证据）")
    private Long caseId;

    @Schema(description = "用户针对缺失字段的补充信息（追问后的下一轮输入）")
    private String supplementaryInfo;

    @Schema(description = "是否跳过缺失信息追问（true 时直接以占位符生成）")
    private Boolean skipMissing;
}
