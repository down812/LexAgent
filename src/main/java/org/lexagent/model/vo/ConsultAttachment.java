package org.lexagent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 问诊附件（V2.0：问诊接口直接携带文件）
 * <p>
 * 问诊流程对附件做两件事：
 * 1. 文本提取（PDF/DOCX/TXT/MD 直接解析；图片走 OCR）→ 拼入 Case Analysis 上下文；
 * 2. 图片额外保留原始字节 → 以 Spring AI Media 多模态方式传给 LLM（识别失败降级 OCR 文本）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "问诊附件")
public class ConsultAttachment {

    @Schema(description = "附件名")
    private String fileName;

    @Schema(description = "文件类型(PDF/DOCX/TXT/MD/IMAGE)")
    private String fileType;

    @Schema(description = "MIME 类型（图片多模态调用使用，如 image/png）")
    private String mimeType;

    @Schema(description = "文件原始字节（解析文本时写入临时文件）")
    private byte[] dataBytes;

    @Schema(description = "提取出的文本（图片为 OCR 结果，Supervisor 异步解析后填充）")
    private String extractedText;
}
