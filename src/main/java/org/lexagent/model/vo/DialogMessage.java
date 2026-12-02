package org.lexagent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 对话历史消息（V2.0 多轮回溯）
 * 问诊链路注入模型的历史消息（同会话内此前已发生的问答）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "对话历史消息")
public class DialogMessage {

    @Schema(description = "角色(user/assistant)")
    private String role;

    @Schema(description = "消息内容（assistant 为 FinalLegalAnswer JSON，由服务层摘要化）")
    private String content;
}
