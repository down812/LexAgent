package org.lexagent.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.lexagent.context.LoginContext;
import org.lexagent.exception.BusinessException;
import org.lexagent.exception.BusinessNotFoundException;
import org.lexagent.mapper.DocumentExportMapper;
import org.lexagent.mapper.LegalDocumentMapper;
import org.lexagent.model.entity.DocumentExport;
import org.lexagent.model.entity.LegalDocument;
import org.lexagent.model.vo.DocumentExportVO;
import org.lexagent.service.DocumentExportService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.UUID;

/**
 * 文书导出服务实现（V3.0）
 * <p>
 * DOCX：Apache POI XWPF——标题黑体加粗（一级居中）、正文宋体首行缩进两字符、
 * 列表用文本前缀（•/数字）保证任何办公软件可打开（验收 21.5.1-21.5.4）
 * <p>
 * PDF：PDFBox 直接排版——A4 页面、系统字体（宋体正文/黑体标题）嵌入子集，
 * 中文显示正常（验收 21.5.5-21.5.6）；逐行测量宽度自动换行、自动分页
 */
@Slf4j
@Service
public class DocumentExportServiceImpl implements DocumentExportService {

    @Autowired
    private LegalDocumentMapper legalDocumentMapper;

    @Autowired
    private DocumentExportMapper documentExportMapper;

    /** 导出文件存储目录（服务端私有，不对外暴露） */
    @Value("${lexagent.document.export-dir:exports}")
    private String exportDir;

    /** PDF 正文字体（TTC/TTF），默认 Windows 宋体（代码级默认值保证非 Spring 环境可用，Spring 启动时由配置覆盖） */
    @Value("${lexagent.document.pdf-font-body:C:/Windows/Fonts/simsun.ttc}")
    private String pdfFontBody = "C:/Windows/Fonts/simsun.ttc";

    /** PDF 标题字体，默认 Windows 黑体 */
    @Value("${lexagent.document.pdf-font-heading:C:/Windows/Fonts/simhei.ttf}")
    private String pdfFontHeading = "C:/Windows/Fonts/simhei.ttf";

    private static final String PLACEHOLDER_MARK = "【待补充";

    // ==================== 导出入口 ====================

    @Override
    public DocumentExportVO export(Long documentId, String exportType) {
        Long userId = LoginContext.getUserId();
        Integer userType = LoginContext.getUserType();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (!"DOCX".equalsIgnoreCase(exportType) && !"PDF".equalsIgnoreCase(exportType)) {
            throw new BusinessException("不支持的导出类型：" + exportType);
        }
        LegalDocument document = legalDocumentMapper.selectById(documentId);
        if (document == null) {
            throw new BusinessNotFoundException("文书不存在");
        }
        boolean isSuperAdmin = userType != null && userType == 0;
        if (!document.getUserId().equals(userId) && !isSuperAdmin) {
            throw new BusinessException("无权导出该文书");
        }
        String contentJson = document.getContentJson();
        if (StrUtil.isBlank(contentJson)) {
            throw new BusinessException("文书内容为空，无法导出");
        }

        // 占位符统计（验收 21.5.7：待补充字段在导出前得到提示）
        int placeholderCount = countPlaceholders(extractPlainText(contentJson));

        String type = exportType.toUpperCase();
        LocalDateTime now = LocalDateTime.now();
        Path target = buildTargetPath(document, type, now);

        Date date = new Date();
        DocumentExport record = DocumentExport.builder()
                .documentId(document.getId())
                .versionNo(document.getCurrentVersion())
                .exportType(type)
                .fileName(target.getFileName().toString())
                .exportStatus("SUCCESS")
                .createdAt(date)
                .build();

        try {
            Files.createDirectories(target.getParent());
            if ("DOCX".equals(type)) {
                renderDocx(contentJson, document.getTitle(), target);
            } else {
                renderPdf(contentJson, document.getTitle(), target);
            }
            record.setFilePath(target.toString());
            record.setFileSize(Files.size(target));
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("[DocExport] 导出失败：documentId={}, type={}, err={}", documentId, type, e.getMessage(), e);
            record.setExportStatus("FAILED");
            record.setErrorMsg(StrUtil.sub(e.getMessage() == null ? "渲染异常" : e.getMessage(), 0, 500));
            documentExportMapper.insert(record);
            // 清理半成品文件
            try {
                Files.deleteIfExists(target);
            } catch (Exception ignore) {
                // 忽略
            }
            throw new BusinessException("导出" + type + "失败：" + e.getMessage());
        }

        documentExportMapper.insert(record);
        log.info("[DocExport] 导出成功：documentId={}, type={}, file={}, size={}B",
                documentId, type, record.getFileName(), record.getFileSize());

        return DocumentExportVO.builder()
                .exportId(record.getId())
                .documentId(document.getId())
                .exportType(type)
                .fileName(record.getFileName())
                .fileSize(record.getFileSize())
                .versionNo(record.getVersionNo())
                .placeholderCount(placeholderCount)
                .createdAt(date)
                .build();
    }

    @Override
    public DocumentExport loadForDownload(Long exportId) {
        Long userId = LoginContext.getUserId();
        Integer userType = LoginContext.getUserType();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        DocumentExport record = documentExportMapper.selectById(exportId);
        if (record == null) {
            throw new BusinessNotFoundException("导出记录不存在");
        }
        LegalDocument document = legalDocumentMapper.selectById(record.getDocumentId());
        if (document == null) {
            throw new BusinessNotFoundException("文书不存在");
        }
        boolean isSuperAdmin = userType != null && userType == 0;
        if (!document.getUserId().equals(userId) && !isSuperAdmin) {
            // 未授权用户不能下载其他用户的文件（验收 21.5.8）
            throw new BusinessException("无权下载该文件");
        }
        if (!"SUCCESS".equals(record.getExportStatus())) {
            throw new BusinessException("该记录导出失败，无法下载");
        }
        return record;
    }

    @Override
    public org.lexagent.model.vo.DocumentSampleExportVO renderSampleFile(
            String contentJson, String title, String exportType, String fileBaseName) {
        String type = StrUtil.blankToDefault(exportType, "DOCX").toUpperCase();
        if (!"DOCX".equals(type) && !"PDF".equals(type)) {
            throw new BusinessException("不支持的样例导出类型：" + exportType);
        }
        Path target = null;
        try {
            String ext = type.toLowerCase();
            target = Files.createTempFile("lexagent-sample-", "." + ext);
            if ("DOCX".equals(type)) {
                renderDocx(contentJson, title, target);
            } else {
                renderPdf(contentJson, title, target);
            }
            byte[] content = Files.readAllBytes(target);
            String fileName = sanitizeFileName(fileBaseName) + "." + ext;
            log.info("[DocExport] 样例渲染完成：title={}, type={}, size={}B", title, type, content.length);
            return new org.lexagent.model.vo.DocumentSampleExportVO(fileName, content);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("[DocExport] 样例渲染失败：{}", e.getMessage(), e);
            throw new BusinessException("样例渲染失败：" + e.getMessage());
        } finally {
            if (target != null) {
                try {
                    Files.deleteIfExists(target);
                } catch (Exception ignore) {
                    // 忽略临时文件清理失败
                }
            }
        }
    }

    private Path buildTargetPath(LegalDocument document, String type, LocalDateTime now) {
        String safeName = sanitizeFileName(document.getTitle());
        String fileName = safeName + "_" + now.format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")) + "." + type.toLowerCase();
        String subDir = now.format(DateTimeFormatter.ofPattern("yyyyMM"));
        return Paths.get(exportDir, subDir, UUID.randomUUID().toString().substring(0, 8) + "_" + fileName);
    }

    /** 文件名清洗：去除非法字符与首尾空白 */
    private String sanitizeFileName(String name) {
        String cleaned = StrUtil.blankToDefault(name, "法律文书")
                .replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_")
                .trim();
        return StrUtil.sub(cleaned, 0, 80);
    }

    // ==================== Tiptap JSON 解析 ====================

    private JSONObject parseDoc(String contentJson, String title) {
        JSONObject doc;
        try {
            doc = JSONUtil.parseObj(contentJson);
        } catch (Exception e) {
            throw new BusinessException("文书内容结构异常，无法导出");
        }
        if (!"doc".equals(doc.getStr("type")) || !(doc.get("content") instanceof JSONArray)) {
            throw new BusinessException("文书内容结构异常，无法导出");
        }
        return doc;
    }

    /** 提取全部正文文本（占位符统计用） */
    private String extractPlainText(String contentJson) {
        StringBuilder sb = new StringBuilder();
        collectText(JSONUtil.parse(contentJson), sb);
        return sb.toString();
    }

    private void collectText(Object node, StringBuilder sb) {
        if (node instanceof JSONObject obj) {
            if ("text".equals(obj.getStr("type"))) {
                sb.append(obj.getStr("text", ""));
            }
            for (String key : obj.keySet()) {
                collectText(obj.get(key), sb);
            }
        } else if (node instanceof JSONArray arr) {
            for (Object item : arr) {
                collectText(item, sb);
            }
        }
    }

    private int countPlaceholders(String text) {
        if (StrUtil.isBlank(text)) {
            return 0;
        }
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(PLACEHOLDER_MARK, idx)) >= 0) {
            count++;
            idx += PLACEHOLDER_MARK.length();
        }
        return count;
    }

    /** 提取节点内全部 text 文本（无子节点返回空串） */
    private String nodeText(JSONObject node) {
        StringBuilder sb = new StringBuilder();
        collectTextOf(node, sb);
        return sb.toString();
    }

    private void collectTextOf(JSONObject node, StringBuilder sb) {
        if ("text".equals(node.getStr("type"))) {
            sb.append(node.getStr("text", ""));
            return;
        }
        Object content = node.get("content");
        if (content instanceof JSONArray arr) {
            for (Object item : arr) {
                if (item instanceof JSONObject child) {
                    collectTextOf(child, sb);
                }
            }
        }
    }

    // ==================== DOCX 渲染（Apache POI） ====================

    /** 包级可见：供渲染冒烟测试直接调用 */
    void renderDocx(String contentJson, String title, Path target) throws Exception {
        JSONObject doc = parseDoc(contentJson, title);
        try (XWPFDocument document = new XWPFDocument();
             OutputStream out = new FileOutputStream(target.toFile())) {
            renderDocxNodes(document, doc.getJSONArray("content"), false);
            document.write(out);
        }
    }

    /**
     * 递归渲染节点
     *
     * @param inListItem 是否处于列表项内部（列表项段落不做首行缩进）
     */
    private void renderDocxNodes(XWPFDocument document, JSONArray nodes, boolean inListItem) {
        if (nodes == null) {
            return;
        }
        for (Object item : nodes) {
            if (!(item instanceof JSONObject node)) {
                continue;
            }
            String type = node.getStr("type");
            switch (type == null ? "" : type) {
                case "heading" -> {
                    int level = node.getJSONObject("attrs") != null
                            ? node.getJSONObject("attrs").getInt("level", 2) : 2;
                    addDocxHeading(document, nodeText(node), level);
                }
                case "paragraph" -> addDocxParagraph(document, nodeText(node),
                        inListItem ? 0 : 480);
                case "bulletList" -> renderDocxList(document, node.getJSONArray("content"), "• ");
                case "orderedList" -> renderDocxOrderedList(document, node.getJSONArray("content"));
                default -> {
                    // 未知节点：尝试按段落渲染
                    String text = nodeText(node);
                    if (StrUtil.isNotBlank(text)) {
                        addDocxParagraph(document, text, inListItem ? 0 : 480);
                    }
                }
            }
        }
    }

    /** 无序列表：• 前缀 */
    private void renderDocxList(XWPFDocument document, JSONArray items, String prefix) {
        if (items == null) {
            return;
        }
        for (Object item : items) {
            if (item instanceof JSONObject listItem) {
                addDocxParagraph(document, prefix + nodeText(listItem), 0);
            }
        }
    }

    /** 有序列表：数字前缀（列表不丢失，验收 21.5.4） */
    private void renderDocxOrderedList(XWPFDocument document, JSONArray items) {
        if (items == null) {
            return;
        }
        int no = 1;
        for (Object item : items) {
            if (item instanceof JSONObject listItem) {
                addDocxParagraph(document, no + ". " + nodeText(listItem), 0);
                no++;
            }
        }
    }

    private void addDocxHeading(XWPFDocument document, String text, int level) {
        if (StrUtil.isBlank(text)) {
            return;
        }
        XWPFParagraph p = document.createParagraph();
        if (level == 1) {
            p.setAlignment(ParagraphAlignment.CENTER);
        }
        XWPFRun run = p.createRun();
        run.setText(text);
        run.setBold(true);
        run.setFontSize(level == 1 ? 16 : level == 2 ? 14 : 12);
        run.setFontFamily("黑体");
        p.setSpacingBefore(level == 1 ? 120 : 200);
        p.setSpacingAfter(120);
    }

    private void addDocxParagraph(XWPFDocument document, String text, int firstLineIndent) {
        if (StrUtil.isBlank(text)) {
            return;
        }
        XWPFParagraph p = document.createParagraph();
        if (firstLineIndent > 0) {
            p.setFirstLineIndent(firstLineIndent);
        }
        XWPFRun run = p.createRun();
        run.setText(text);
        run.setFontSize(12);
        run.setFontFamily("宋体");
    }

    // ==================== PDF 渲染（PDFBox 直接排版） ====================

    /** 包级可见：供渲染冒烟测试直接调用 */
    void renderPdf(String contentJson, String title, Path target) throws Exception {
        JSONObject doc = parseDoc(contentJson, title);
        File bodyFontFile = resolveFontFile(pdfFontBody, "正文字体");
        File headingFontFile = resolveFontFile(pdfFontHeading, "标题字体");

        try (PDDocument pdf = new PDDocument()) {
            PDType0Font bodyFont = loadFont(pdf, bodyFontFile);
            PDType0Font headingFont = loadFont(pdf, headingFontFile);

            PdfCanvas canvas = new PdfCanvas(pdf, bodyFont, headingFont);
            renderPdfNodes(canvas, doc.getJSONArray("content"));
            canvas.close();

            pdf.save(target.toFile());
        }
    }

    private File resolveFontFile(String configuredPath, String label) {
        File f = new File(configuredPath);
        if (!f.exists()) {
            throw new BusinessException("未找到" + label + "（" + configuredPath
                    + "），请通过 lexagent.document.pdf-font-* 配置指定可用的中文字体文件");
        }
        return f;
    }

    /**
     * 加载字体：TTF 直接加载；TTC（TrueTypeCollection）按名称取第一个可用字体
     * 注意：TTC 的 TrueTypeFont 不能提前关闭，PDFBox 在 save 时才做子集嵌入
     */
    private PDType0Font loadFont(PDDocument pdf, File fontFile) throws Exception {
        String name = fontFile.getName().toLowerCase();
        if (name.endsWith(".ttc")) {
            org.apache.fontbox.ttf.TrueTypeCollection ttc =
                    new org.apache.fontbox.ttf.TrueTypeCollection(fontFile);
            org.apache.fontbox.ttf.TrueTypeFont ttf = null;
            for (String candidate : new String[]{"SimSun", "NSimSun", "Microsoft YaHei"}) {
                ttf = ttc.getFontByName(candidate);
                if (ttf != null) {
                    break;
                }
            }
            if (ttf == null) {
                // 名称未命中时取集合中第一个字体兜底
                java.util.concurrent.atomic.AtomicReference<org.apache.fontbox.ttf.TrueTypeFont> first =
                        new java.util.concurrent.atomic.AtomicReference<>();
                ttc.processAllFonts(font -> first.compareAndSet(null, font));
                ttf = first.get();
            }
            if (ttf == null) {
                throw new BusinessException("字体集合中未找到可用字体：" + fontFile.getPath());
            }
            return PDType0Font.load(pdf, ttf, true);
        }
        return PDType0Font.load(pdf, fontFile);
    }

    /**
     * PDF 排版画布：逐行绘制、宽度测量换行、自动分页
     */
    private class PdfCanvas implements AutoCloseable {
        private static final float PAGE_W = PDRectangle.A4.getWidth();   // 595pt
        private static final float PAGE_H = PDRectangle.A4.getHeight();  // 842pt
        private static final float MARGIN = 56f;
        private static final float BOTTOM = 64f;

        private final PDDocument pdf;
        private final PDFont bodyFont;
        private final PDFont headingFont;

        private PDPageContentStream cs;
        private float y;
        private boolean closed = false;

        PdfCanvas(PDDocument pdf, PDFont bodyFont, PDFont headingFont) throws Exception {
            this.pdf = pdf;
            this.bodyFont = bodyFont;
            this.headingFont = headingFont;
            newPage();
        }

        private void newPage() throws Exception {
            if (cs != null) {
                cs.close();
            }
            PDPage page = new PDPage(PDRectangle.A4);
            pdf.addPage(page);
            cs = new PDPageContentStream(pdf, page);
            y = PAGE_H - MARGIN;
        }

        /** 确保有足够纵向空间，不足则换页 */
        private void ensureSpace(float lineHeight) throws Exception {
            if (y - lineHeight < BOTTOM) {
                newPage();
            }
        }

        private float textWidth(String text, PDFont font, float size) throws Exception {
            return font.getStringWidth(text) * size / 1000f;
        }

        /** 按宽度贪心折行 */
        private java.util.List<String> wrap(String text, PDFont font, float size, float maxWidth) throws Exception {
            java.util.List<String> lines = new java.util.ArrayList<>();
            int start = 0;
            int n = text.length();
            while (start < n) {
                int end = start;
                int lastFit = start + 1;
                while (end < n) {
                    // 逐字推进找最大可容纳长度（中文场景逐字断行可接受）
                    end++;
                    if (textWidth(text.substring(start, end), font, size) <= maxWidth) {
                        lastFit = end;
                    } else {
                        break;
                    }
                }
                if (lastFit <= start) {
                    lastFit = start + 1; // 单字超宽也强制放一行
                }
                lines.add(text.substring(start, lastFit));
                start = lastFit;
            }
            return lines;
        }

        private void drawLine(String text, PDFont font, float size,
                              float indent, boolean centered, float lineHeight) throws Exception {
            ensureSpace(lineHeight);
            float x = MARGIN + indent;
            if (centered) {
                float w = textWidth(text, font, size);
                x = (PAGE_W - w) / 2f;
                if (x < MARGIN) {
                    x = MARGIN;
                }
            }
            cs.beginText();
            cs.setFont(font, size);
            cs.newLineAtOffset(x, y - size);
            cs.showText(text);
            cs.endText();
            y -= lineHeight;
        }

        void drawHeading(String text, int level) throws Exception {
            float size = level == 1 ? 18f : level == 2 ? 15f : 13f;
            float lineHeight = size + 8f;
            if (level == 1) {
                y -= 8f; // 一级标题前留白
            }
            for (String line : wrap(text, headingFont, size, PAGE_W - 2 * MARGIN)) {
                drawLine(line, headingFont, size, 0, level == 1, lineHeight);
            }
            y -= 4f;
        }

        void drawParagraph(String text, float indent) throws Exception {
            if (StrUtil.isBlank(text)) {
                return;
            }
            float size = 12f;
            float lineHeight = size * 1.7f;
            // 按显式换行拆段内行，再逐段折行；首行缩进两字符
            String[] segments = text.split("\n");
            boolean first = true;
            for (String seg : segments) {
                if (StrUtil.isBlank(seg)) {
                    y -= lineHeight / 2f;
                    continue;
                }
                java.util.List<String> lines = wrap(seg, bodyFont, size,
                        PAGE_W - 2 * MARGIN - indent);
                for (int i = 0; i < lines.size(); i++) {
                    float lineIndent = (first && i == 0) ? indent : 0f;
                    drawLine(lines.get(i), bodyFont, size, lineIndent, false, lineHeight);
                }
                first = false;
            }
        }

        void drawListItem(String text, String prefix) throws Exception {
            float size = 12f;
            float lineHeight = size * 1.7f;
            float indent = 24f;
            // 前缀
            drawLine(prefix, bodyFont, size, indent, false, lineHeight);
            // 内容续行（与前缀对齐）
            java.util.List<String> lines = wrap(text, bodyFont, size,
                    PAGE_W - 2 * MARGIN - indent - 16f);
            for (String line : lines) {
                drawLine(line, bodyFont, size, indent + 16f, false, lineHeight);
            }
        }

        void blank(float height) {
            y -= height;
        }

        @Override
        public void close() throws Exception {
            if (!closed && cs != null) {
                cs.close();
                closed = true;
            }
        }
    }

    private void renderPdfNodes(PdfCanvas canvas, JSONArray nodes) throws Exception {
        if (nodes == null) {
            return;
        }
        for (Object item : nodes) {
            if (!(item instanceof JSONObject node)) {
                continue;
            }
            String type = node.getStr("type");
            switch (type == null ? "" : type) {
                case "heading" -> {
                    int level = node.getJSONObject("attrs") != null
                            ? node.getJSONObject("attrs").getInt("level", 2) : 2;
                    canvas.drawHeading(nodeText(node), level);
                }
                case "paragraph" -> canvas.drawParagraph(nodeText(node), 24f);
                case "bulletList" -> {
                    for (Object li : node.getJSONArray("content") == null
                            ? new JSONArray() : node.getJSONArray("content")) {
                        if (li instanceof JSONObject listItem) {
                            canvas.drawListItem(nodeText(listItem), "• ");
                        }
                    }
                }
                case "orderedList" -> {
                    int no = 1;
                    for (Object li : node.getJSONArray("content") == null
                            ? new JSONArray() : node.getJSONArray("content")) {
                        if (li instanceof JSONObject listItem) {
                            canvas.drawListItem(nodeText(listItem), no + ". ");
                            no++;
                        }
                    }
                }
                default -> {
                    String text = nodeText(node);
                    if (StrUtil.isNotBlank(text)) {
                        canvas.drawParagraph(text, 24f);
                    }
                }
            }
        }
    }
}
