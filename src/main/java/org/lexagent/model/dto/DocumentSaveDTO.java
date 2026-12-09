package org.lexagent.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文书内容保存 DTO（V3.0）
 * <p>
 * 并发控制：expectedVersion 为客户端所见版本号，与服务端 current_version 不一致时拒绝保存（防覆盖）。
 * 自动保存与手动保存的差异（需求 13.2.5）：
 * - 自动保存 createVersion=false：只更新主表 content_json，不创建版本记录
 * - 手动保存 createVersion=true：更新主表并创建 USER_EDIT 版本记录（current_version+1）
 */
@Data
@Schema(description = "文书内容保存请求")
public class DocumentSaveDTO {

    @Schema(description = "文书标题（可空，仅手动保存时可修改）")
    private String title;

    @Schema(description = "文书内容（Tiptap JSON 字符串，必填）")
    private String contentJson;

    @Schema(description = "客户端所见版本号（并发冲突检测）")
    private Integer expectedVersion;

    @Schema(description = "是否创建版本记录（手动保存 true / 自动保存 false）")
    private Boolean createVersion;
}
