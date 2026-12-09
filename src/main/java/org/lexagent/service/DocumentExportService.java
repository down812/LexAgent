package org.lexagent.service;

import org.lexagent.model.entity.DocumentExport;
import org.lexagent.model.vo.DocumentExportVO;

/**
 * 文书导出服务（V3.0）
 * <p>
 * 结构化 Tiptap JSON → DOCX（Apache POI）/ PDF（PDFBox 直接排版，中文字体嵌入）。
 * LibreOffice 无头转换方案因外部依赖不可控改为纯 Java 实现。
 * 导出记录落库 document_exports；文件服务端存储，下载走权限接口。
 */
public interface DocumentExportService {

    /**
     * 导出文书文件并落库导出记录
     *
     * @param documentId 文书ID
     * @param exportType 导出类型 DOCX / PDF
     * @return 导出结果（含占位符统计，供前端导出前提示）
     * @throws org.lexagent.exception.BusinessException 无权访问 / 类型不支持 / 渲染失败
     */
    DocumentExportVO export(Long documentId, String exportType);

    /**
     * 加载导出记录（含属主校验），供下载接口使用
     *
     * @param exportId 导出记录ID
     * @return 导出记录实体（含服务端文件路径）
     */
    DocumentExport loadForDownload(Long exportId);

    /**
     * 渲染样例文件（模板预览用）：临时文件渲染 → 读取字节 → 删除临时文件
     * 不落 document_exports 记录
     *
     * @param contentJson  文书内容 Tiptap JSON（样例为骨架+占位符）
     * @param title        文书标题
     * @param exportType   DOCX / PDF
     * @param fileBaseName 文件基础名（不含扩展名）
     * @return 文件名与内容
     */
    org.lexagent.model.vo.DocumentSampleExportVO renderSampleFile(
            String contentJson, String title, String exportType, String fileBaseName);
}
