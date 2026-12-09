package org.lexagent.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.lexagent.exception.BusinessException;
import org.lexagent.mapper.DocumentTemplateMapper;
import org.lexagent.mapper.DocumentTypeMapper;
import org.lexagent.mapper.LegalDocumentMapper;
import org.lexagent.model.dto.DocumentTemplateAdminDTO;
import org.lexagent.model.entity.DocumentTemplate;
import org.lexagent.model.entity.DocumentType;
import org.lexagent.model.entity.LegalDocument;
import org.lexagent.model.vo.DocumentSampleExportVO;
import org.lexagent.model.vo.DocumentTemplateAdminVO;
import org.lexagent.model.vo.DocumentTemplateStatsVO;
import org.lexagent.service.DocumentExportService;
import org.lexagent.service.DocumentTemplateService;
import org.lexagent.service.agent.DocumentDraftAgentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 文书模板服务实现（V3.0 管理员自定义模板）
 * <p>
 * 保存前做 JSON 结构校验（防坏模板污染生成链路）：
 * - template_json：title + sections[]（type/title/contentType，contentType ∈ FIELDS/LIST/PARAGRAPH）
 * - field_schema：fields[]（key/label/requiredLevel ∈ REQUIRED/RECOMMENDED/OPTIONAL）
 * 类型字典与模板一体保存；更新时模板版本 +1（历史版本 enabled 置 0 保留可追溯）。
 */
@Slf4j
@Service
public class DocumentTemplateServiceImpl implements DocumentTemplateService {

    @Autowired
    private DocumentTemplateMapper documentTemplateMapper;

    @Autowired
    private DocumentTypeMapper documentTypeMapper;

    @Autowired
    private org.lexagent.service.DocumentTypeService documentTypeService;

    @Autowired
    private LegalDocumentMapper legalDocumentMapper;

    @Autowired
    private DocumentDraftAgentService documentDraftAgent;

    @Autowired
    private DocumentExportService documentExportService;

    private static final Set<String> VALID_CONTENT_TYPES = Set.of("FIELDS", "LIST", "PARAGRAPH");
    private static final Set<String> VALID_REQUIRED_LEVELS = Set.of("REQUIRED", "RECOMMENDED", "OPTIONAL");

    // ==================== 生成链路查询 ====================

    @Override
    public DocumentTemplate getEnabledByType(String documentType) {
        if (documentType == null || documentType.isEmpty()) {
            return null;
        }
        return documentTemplateMapper.selectOne(
                new LambdaQueryWrapper<DocumentTemplate>()
                        .eq(DocumentTemplate::getDocumentType, documentType)
                        .eq(DocumentTemplate::getEnabled, 1)
                        .orderByDesc(DocumentTemplate::getTemplateVersion)
                        .last("LIMIT 1"));
    }

    // ==================== 管理端 ====================

    @Override
    public List<DocumentTemplateAdminVO> adminList() {
        List<DocumentType> types = documentTypeMapper.selectList(
                new LambdaQueryWrapper<DocumentType>()
                        .orderByAsc(DocumentType::getSort)
                        .orderByAsc(DocumentType::getId));
        List<DocumentTemplateAdminVO> result = new ArrayList<>();
        for (DocumentType type : types) {
            DocumentTemplate latest = getEnabledByType(type.getTypeCode());
            result.add(DocumentTemplateAdminVO.builder()
                    .documentType(type.getTypeCode())
                    .typeName(type.getTypeName())
                    .intentKeywords(type.getIntentKeywords())
                    .description(type.getDescription())
                    .sort(type.getSort())
                    .enabled(type.getEnabled())
                    .builtin(type.getBuiltin())
                    .templateVersion(latest != null ? latest.getTemplateVersion() : null)
                    .templateJson(latest != null ? latest.getTemplateJson() : null)
                    .fieldSchema(latest != null ? latest.getFieldSchema() : null)
                    .typeCreatedAt(type.getCreatedAt())
                    .build());
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DocumentTemplateAdminVO saveTemplate(DocumentTemplateAdminDTO dto, boolean isNewType) {
        if (dto == null || StrUtil.isBlank(dto.getDocumentType())) {
            throw new BusinessException("类型编码不能为空");
        }
        String typeCode = dto.getDocumentType().trim().toUpperCase();
        if (!typeCode.matches("[A-Z][A-Z0-9_]{2,90}")) {
            throw new BusinessException("类型编码需为大写字母开头的大写字母/数字/下划线组合（3-100 字符）");
        }
        if (StrUtil.isBlank(dto.getTypeName())) {
            throw new BusinessException("类型中文名不能为空");
        }

        // 1. 结构校验（校验失败抛 BusinessException，不入库）
        validateTemplateJson(dto.getTemplateJson());
        validateFieldSchema(dto.getFieldSchema());

        // 2. 类型字典联动：不存在创建，存在更新名称/关键词/描述
        DocumentType type = documentTypeMapper.selectOne(
                new LambdaQueryWrapper<DocumentType>()
                        .eq(DocumentType::getTypeCode, typeCode));
        Date now = new Date();
        if (type == null) {
            if (!isNewType) {
                throw new BusinessException("类型[" + typeCode + "]不存在，无法按更新模式保存");
            }
            type = DocumentType.builder()
                    .typeCode(typeCode)
                    .typeName(dto.getTypeName().trim())
                    .intentKeywords(StrUtil.blankToDefault(dto.getIntentKeywords(), dto.getTypeName().trim()))
                    .description(dto.getDescription())
                    .enabled(1)
                    .sort(dto.getSort() != null ? dto.getSort() : 99)
                    .builtin(0)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            documentTypeMapper.insert(type);
            log.info("[TemplateAdmin] 新增文书类型：{}", typeCode);
        } else {
            type.setTypeName(dto.getTypeName().trim());
            type.setIntentKeywords(dto.getIntentKeywords());
            type.setDescription(dto.getDescription());
            if (dto.getSort() != null) {
                type.setSort(dto.getSort());
            }
            type.setEnabled(1);
            type.setUpdatedAt(now);
            documentTypeMapper.updateById(type);
        }

        // 3. 模板版本管理：更新时版本+1，历史版本 enabled 置 0
        DocumentTemplate latest = getEnabledByType(typeCode);
        int newVersion = latest != null ? latest.getTemplateVersion() + 1 : 1;
        if (latest != null) {
            DocumentTemplate old = new DocumentTemplate();
            old.setId(latest.getId());
            old.setEnabled(0);
            documentTemplateMapper.updateById(old);
        }
        DocumentTemplate template = DocumentTemplate.builder()
                .documentType(typeCode)
                .templateName(dto.getTypeName().trim() + "模板")
                .templateJson(dto.getTemplateJson())
                .fieldSchema(dto.getFieldSchema())
                .templateVersion(newVersion)
                .enabled(1)
                .build();
        documentTemplateMapper.insert(template);
        log.info("[TemplateAdmin] 保存模板：type={}, version={}", typeCode, newVersion);

        return adminListOf(type, template);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void disableTemplate(String documentType) {
        DocumentType type = documentTypeMapper.selectOne(
                new LambdaQueryWrapper<DocumentType>()
                        .eq(DocumentType::getTypeCode, documentType));
        if (type == null) {
            throw new BusinessException("类型不存在");
        }
        type.setEnabled(0);
        type.setUpdatedAt(new Date());
        documentTypeMapper.updateById(type);

        // 该类型全部历史模板一并停用
        DocumentTemplate patch = new DocumentTemplate();
        patch.setEnabled(0);
        int affected = documentTemplateMapper.update(patch,
                new LambdaQueryWrapper<DocumentTemplate>()
                        .eq(DocumentTemplate::getDocumentType, documentType));
        log.info("[TemplateAdmin] 停用文书类型：{}，停用模板 {} 条", documentType, affected);
    }

    // ==================== 结构校验 ====================

    /**
     * 校验 template_json：title 必须为字符串，sections 数组每项
     * type/title 必填、contentType ∈ {FIELDS, LIST, PARAGRAPH}、type 不重复
     */
    private void validateTemplateJson(String templateJson) {
        if (StrUtil.isBlank(templateJson)) {
            throw new BusinessException("模板章节结构（template_json）不能为空");
        }
        JSONObject root;
        try {
            root = JSONUtil.parseObj(templateJson);
        } catch (Exception e) {
            throw new BusinessException("template_json 不是合法 JSON：" + e.getMessage());
        }
        if (StrUtil.isBlank(root.getStr("title"))) {
            throw new BusinessException("template_json 缺少 title（文书标题）");
        }
        JSONArray sections = root.getJSONArray("sections");
        if (sections == null || sections.isEmpty()) {
            throw new BusinessException("template_json 缺少 sections（章节列表）或为空");
        }
        Set<String> typeKeys = new HashSet<>();
        for (int i = 0; i < sections.size(); i++) {
            JSONObject section = sections.getJSONObject(i);
            if (section == null) {
                throw new BusinessException("sections[" + i + "] 不是合法对象");
            }
            String type = section.getStr("type");
            String title = section.getStr("title");
            String contentType = section.getStr("contentType");
            if (StrUtil.isBlank(type)) {
                throw new BusinessException("sections[" + i + "] 缺少 type（章节编码）");
            }
            if (StrUtil.isBlank(title)) {
                throw new BusinessException("sections[" + i + "] 缺少 title（章节标题）");
            }
            if (!VALID_CONTENT_TYPES.contains(contentType)) {
                throw new BusinessException("sections[" + i + "] 的 contentType 必须为 FIELDS/LIST/PARAGRAPH，当前："
                        + StrUtil.blankToDefault(contentType, "空"));
            }
            if (!typeKeys.add(type)) {
                throw new BusinessException("sections[" + i + "] 的章节编码重复：" + type);
            }
        }
    }

    /**
     * 校验 field_schema：fields 数组每项 key/label/requiredLevel 必填且合法、key 不重复；
     * rules 为可选对象
     */
    private void validateFieldSchema(String fieldSchema) {
        if (StrUtil.isBlank(fieldSchema)) {
            throw new BusinessException("字段定义与校验规则（field_schema）不能为空");
        }
        JSONObject root;
        try {
            root = JSONUtil.parseObj(fieldSchema);
        } catch (Exception e) {
            throw new BusinessException("field_schema 不是合法 JSON：" + e.getMessage());
        }
        JSONArray fields = root.getJSONArray("fields");
        if (fields == null) {
            throw new BusinessException("field_schema 缺少 fields（字段清单，可为空数组）");
        }
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < fields.size(); i++) {
            JSONObject field = fields.getJSONObject(i);
            if (field == null) {
                throw new BusinessException("fields[" + i + "] 不是合法对象");
            }
            String key = field.getStr("key");
            String label = field.getStr("label");
            String level = field.getStr("requiredLevel");
            if (StrUtil.isBlank(key)) {
                throw new BusinessException("fields[" + i + "] 缺少 key（字段标识）");
            }
            if (StrUtil.isBlank(label)) {
                throw new BusinessException("fields[" + i + "] 缺少 label（字段中文名）");
            }
            if (!VALID_REQUIRED_LEVELS.contains(level)) {
                throw new BusinessException("fields[" + i + "] 的 requiredLevel 必须为 REQUIRED/RECOMMENDED/OPTIONAL");
            }
            if (!keys.add(key)) {
                throw new BusinessException("fields[" + i + "] 的字段 key 重复：" + key);
            }
        }
        // rules 可选；存在但不是对象时直接拒绝
        if (root.containsKey("rules") && !(root.get("rules") instanceof JSONObject)) {
            throw new BusinessException("field_schema.rules 必须为对象");
        }
    }

    // ==================== 使用统计 ====================

    @Override
    public List<DocumentTemplateStatsVO> usageStats() {
        // 按类型聚合文书数据（MP 自动追加 deleted=0 逻辑删除条件）
        List<Map<String, Object>> rows = legalDocumentMapper.selectMaps(
                new QueryWrapper<LegalDocument>()
                        .select("document_type",
                                "COUNT(*) AS docCount",
                                "SUM(CASE WHEN created_at >= DATE_SUB(NOW(), INTERVAL 30 DAY) THEN 1 ELSE 0 END) AS last30",
                                "SUM(CASE WHEN status = 'CONFIRMED' THEN 1 ELSE 0 END) AS confirmed",
                                "SUM(CASE WHEN review_status = 'PASSED' THEN 1 ELSE 0 END) AS reviewPassed",
                                "MAX(created_at) AS lastGenerated")
                        .groupBy("document_type"));
        Map<String, Map<String, Object>> statsByType = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Object key = row.get("document_type");
            if (key != null) {
                statsByType.put(String.valueOf(key), row);
            }
        }

        List<DocumentTemplateStatsVO> result = new ArrayList<>();
        for (DocumentType type : documentTypeMapper.selectList(
                new LambdaQueryWrapper<DocumentType>()
                        .orderByAsc(DocumentType::getSort)
                        .orderByAsc(DocumentType::getId))) {
            Map<String, Object> s = statsByType.get(type.getTypeCode());
            int docCount = intVal(s, "docCount");
            int reviewPassed = intVal(s, "reviewPassed");
            result.add(DocumentTemplateStatsVO.builder()
                    .documentType(type.getTypeCode())
                    .typeName(type.getTypeName())
                    .enabled(type.getEnabled())
                    .docCount(docCount)
                    .last30Count(intVal(s, "last30"))
                    .confirmedCount(intVal(s, "confirmed"))
                    .reviewPassRate(docCount > 0 ? (int) Math.round(reviewPassed * 100.0 / docCount) : null)
                    .lastGeneratedAt(dateVal(s, "lastGenerated"))
                    .build());
        }
        return result;
    }

    private int intVal(Map<String, Object> row, String key) {
        if (row == null) {
            return 0;
        }
        Object v = row.get(key);
        return v instanceof Number n ? n.intValue() : 0;
    }

    private Date dateVal(Map<String, Object> row, String key) {
        if (row == null) {
            return null;
        }
        Object v = row.get(key);
        return v instanceof Date d ? d : null;
    }

    // ==================== 样例导出（预览文书效果） ====================

    @Override
    public DocumentSampleExportVO exportSample(String typeCode, String exportType) {
        String type = StrUtil.blankToDefault(exportType, "DOCX").toUpperCase();
        if (!"DOCX".equals(type) && !"PDF".equals(type)) {
            throw new BusinessException("不支持的样例导出类型：" + exportType);
        }
        DocumentTemplate template = getEnabledByType(typeCode);
        if (template == null) {
            throw new BusinessException("该类型没有启用模板，请先保存模板");
        }
        String title = extractTemplateTitle(template.getTemplateJson());
        // 骨架内容：标题 + 章节标题 + 【待补充】占位（复用 Draft Agent 骨架构建，零编造信息）
        String skeleton = documentDraftAgent.buildSkeletonJson(
                template.getTemplateJson(), template.getFieldSchema());
        String fileBaseName = "样例-" + StrUtil.blankToDefault(
                documentTypeService.resolveTypeName(typeCode), typeCode)
                + "-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        return documentExportService.renderSampleFile(skeleton, title, type, fileBaseName);
    }

    private String extractTemplateTitle(String templateJson) {
        try {
            String title = JSONUtil.parseObj(StrUtil.blankToDefault(templateJson, "{}")).getStr("title");
            if (StrUtil.isNotBlank(title)) {
                return title;
            }
        } catch (Exception ignore) {
            // 回退默认标题
        }
        return "法律文书样例";
    }

    private DocumentTemplateAdminVO adminListOf(DocumentType type, DocumentTemplate template) {
        return DocumentTemplateAdminVO.builder()
                .documentType(type.getTypeCode())
                .typeName(type.getTypeName())
                .intentKeywords(type.getIntentKeywords())
                .description(type.getDescription())
                .sort(type.getSort())
                .enabled(type.getEnabled())
                .builtin(type.getBuiltin())
                .templateVersion(template.getTemplateVersion())
                .templateJson(template.getTemplateJson())
                .fieldSchema(template.getFieldSchema())
                .typeCreatedAt(type.getCreatedAt())
                .build();
    }
}
