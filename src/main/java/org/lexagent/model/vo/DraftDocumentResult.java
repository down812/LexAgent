package org.lexagent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Document Draft Agent 输出 VO（V3.0）
 * 内容为 Tiptap JSON 字符串；missingFields 为起草时无法从上下文获得的字段 key
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "文书草稿生成结果")
public class DraftDocumentResult {

    @Schema(description = "文书标题")
    private String title;

    @Schema(description = "文书内容（Tiptap JSON 字符串）")
    private String contentJson;

    @Schema(description = "起草时无法获得的字段key列表")
    private List<String> missingFields;

    @Schema(description = "起草说明")
    private String notes;

    @Schema(description = "反幻觉清洗：替换掉的疑似编造值列表")
    private List<String> fabricatedValues;
}
