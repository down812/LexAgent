package org.lexagent.service.impl;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 文书导出渲染冒烟测试（V3.0 阶段五）
 * 验证：DOCX 可生成且内容完整；PDF 生成且用 PDFTextStripper 提取到的中文无损（验收 21.5.1-21.5.6）
 */
class DocumentExportRenderTest {

    private static final String SAMPLE_JSON = """
            {
              "type": "doc",
              "content": [
                { "type": "heading", "attrs": { "level": 1 }, "content": [ { "type": "text", "text": "劳动人事争议仲裁申请书" } ] },
                { "type": "heading", "attrs": { "level": 2 }, "content": [ { "type": "text", "text": "申请人信息" } ] },
                { "type": "paragraph", "content": [ { "type": "text", "text": "申请人：张三，男，【待补充：身份证号码】，汉族。被申请人：某某科技有限公司。申请人与被申请人因劳动报酬产生争议。" } ] },
                { "type": "heading", "attrs": { "level": 2 }, "content": [ { "type": "text", "text": "仲裁请求" } ] },
                { "type": "orderedList", "content": [
                  { "type": "listItem", "content": [ { "type": "paragraph", "content": [ { "type": "text", "text": "请求裁决被申请人支付拖欠工资30000元" } ] } ] },
                  { "type": "listItem", "content": [ { "type": "paragraph", "content": [ { "type": "text", "text": "请求裁决被申请人支付经济补偿金15000元" } ] } ] }
                ] },
                { "type": "bulletList", "content": [
                  { "type": "listItem", "content": [ { "type": "paragraph", "content": [ { "type": "text", "text": "劳动合同原件一份" } ] } ] },
                  { "type": "listItem", "content": [ { "type": "paragraph", "content": [ { "type": "text", "text": "工资银行流水两份" } ] } ] }
                ] }
              ]
            }
            """;

    @TempDir
    Path tempDir;

    @Test
    void renderDocxShouldProduceNonEmptyFile() throws Exception {
        DocumentExportServiceImpl service = new DocumentExportServiceImpl();
        Path target = tempDir.resolve("test.docx");
        service.renderDocx(SAMPLE_JSON, "劳动人事争议仲裁申请书", target);

        assertTrue(Files.exists(target), "DOCX 文件未生成");
        long size = Files.size(target);
        assertTrue(size > 2000, "DOCX 文件过小，疑似内容缺失：" + size + "B");
    }

    @Test
    void renderPdfShouldKeepChineseTextExtractable() throws Exception {
        DocumentExportServiceImpl service = new DocumentExportServiceImpl();
        Path target = tempDir.resolve("test.pdf");
        service.renderPdf(SAMPLE_JSON, "劳动人事争议仲裁申请书", target);

        assertTrue(Files.exists(target), "PDF 文件未生成");
        assertTrue(Files.size(target) > 2000, "PDF 文件过小：" + Files.size(target) + "B");

        // 中文可提取且无损（验收 21.5.6：PDF 中文显示正常）
        try (PDDocument pdf = Loader.loadPDF(target.toFile())) {
            String text = new PDFTextStripper().getText(pdf);
            assertNotNull(text);
            assertTrue(text.contains("劳动人事争议仲裁申请书"), "标题缺失");
            assertTrue(text.contains("张三"), "正文中文缺失");
            assertTrue(text.contains("拖欠工资30000元"), "有序列表内容缺失");
            assertTrue(text.contains("劳动合同原件一份"), "无序列表内容缺失");
            assertTrue(text.contains("【待补充"), "占位符缺失");
            assertFalse(text.contains("?") && text.contains("张三?"), "中文出现乱码替换");
        }
    }
}
