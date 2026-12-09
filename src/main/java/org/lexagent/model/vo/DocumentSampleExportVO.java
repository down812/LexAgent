package org.lexagent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 模板样例导出 VO（V3.0）
 * 样例文件不落导出记录，直接返回文件名与内容字节
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "模板样例导出结果")
public class DocumentSampleExportVO {

    @Schema(description = "文件名称（含扩展名）")
    private String fileName;

    @Schema(description = "文件内容")
    private byte[] content;
}
