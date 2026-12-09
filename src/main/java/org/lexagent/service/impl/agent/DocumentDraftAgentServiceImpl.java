package org.lexagent.service.impl.agent;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.lexagent.constants.PromptConstant;
import org.lexagent.model.vo.CaseContextVO;
import org.lexagent.model.vo.DraftDocumentResult;
import org.lexagent.service.LlmService;
import org.lexagent.service.agent.DocumentDraftAgentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Document Draft Agent 实现（V3.0）
 * <p>
 * 核心能力：
 * 1. 模板约束生成：章节结构来自 document_templates，模型只填充内容
 * 2. 防幻觉双保险：
 *    a. 提示词强制：缺失信息必须写【待补充：字段含义】占位符
 *    b. 算法清洗：扫描生成结果中的身份证号/手机号模式，凡上下文中不存在的值一律替换为占位符
 * 3. 信息完整性评估：LLM 顺带返回 missingFields，供编排器决定 NEEDS_INFO 追问
 * 4. 降级：LLM 不可用时按模板生成纯占位符骨架（功能可用但需用户自行填写）
 */
@Slf4j
@Service
public class DocumentDraftAgentServiceImpl implements DocumentDraftAgentService {

    @Autowired
    private LlmService llmService;

    /** 身份证号模式（18位，末位可为X） */
    private static final Pattern ID_CARD_PATTERN = Pattern.compile("\\d{17}[\\dXx]");
    /** 手机号模式 */
    private static final Pattern PHONE_PATTERN = Pattern.compile("1[3-9]\\d{9}");

    @Override
    public DraftDocumentResult draft(String documentType, String templateJson, String fieldSchema,
                                     String userQuery, CaseContextVO caseContext,
                                     String supplementaryInfo, boolean skipMissing) {
        String contextText = caseContext != null
                ? caseContext.toPromptText()
                : "（无案件档案，仅使用用户本次输入中的信息）";
        String supplement = StrUtil.blankToDefault(supplementaryInfo,
                PromptConstant.DOCUMENT_DRAFT_NO_SUPPLEMENT);
        String skipNote = skipMissing ? PromptConstant.DOCUMENT_DRAFT_SKIP_NOTE : "";

        // ========== 1. LLM 起草 ==========
        if (llmService.isAvailable()) {
            try {
                String userPrompt = PromptConstant.DOCUMENT_DRAFT_USER_TEMPLATE.formatted(
                        StrUtil.blankToDefault(templateJson, "{}"),
                        StrUtil.blankToDefault(fieldSchema, "{}"),
                        contextText,
                        StrUtil.blankToDefault(userQuery, ""),
                        supplement,
                        skipNote);
                String raw = llmService.chat(PromptConstant.DOCUMENT_DRAFT_SYSTEM, userPrompt);
                String json = llmService.extractJson(raw);
                JSONObject obj = JSONUtil.parseObj(json);

                String title = StrUtil.blankToDefault(obj.getStr("title"), "法律文书");
                JSONObject contentObj = obj.getJSONObject("contentJson");
                List<String> missingFields = toStringList(obj.getJSONArray("missingFields"));
                String notes = obj.getStr("notes");

                // ========== 2. 结构归一化：确保 Tiptap doc 根节点 ==========
                JSONObject normalized = normalizeContentJson(contentObj, title);

                // ========== 3. 反幻觉清洗：编造的身份证号/手机号替换为占位符 ==========
                List<String> fabricated = new ArrayList<>();
                JSONObject sanitized = sanitizeFabricatedValues(normalized, contextText, fabricated);

                log.info("[DocDraft] 起草完成：title={}, missingFields={}, 清洗编造值={}",
                        title, missingFields, fabricated.size());
                return DraftDocumentResult.builder()
                        .title(title)
                        .contentJson(sanitized.toString())
                        .missingFields(missingFields)
                        .notes(notes)
                        .fabricatedValues(fabricated)
                        .build();
            } catch (Exception e) {
                log.error("[DocDraft] LLM 起草失败，降级为模板骨架：{}", e.getMessage(), e);
            }
        } else {
            log.warn("[DocDraft] LLM 不可用，降级为模板骨架生成");
        }

        // ========== 4. 降级：模板骨架 ==========
        return buildSkeleton(templateJson, fieldSchema);
    }

    /**
     * 结构归一化：保证根节点为 {"type":"doc","content":[...]}
     * 并为缺失 attrs.level 的 heading 补默认级别
     */
    private JSONObject normalizeContentJson(JSONObject contentObj, String title) {
        JSONObject doc;
        if (contentObj == null) {
            doc = new JSONObject();
            doc.set("type", "doc");
            doc.set("content", new JSONArray());
        } else if ("doc".equals(contentObj.getStr("type"))) {
            doc = contentObj;
        } else if (contentObj.containsKey("content")
                && contentObj.get("content") instanceof JSONArray) {
            contentObj.set("type", "doc");
            doc = contentObj;
        } else {
            // 单节点/意外结构：包一层
            doc = new JSONObject();
            doc.set("type", "doc");
            JSONArray arr = new JSONArray();
            arr.add(contentObj);
            doc.set("content", arr);
        }
        Object content = doc.get("content");
        if (!(content instanceof JSONArray arr)) {
            doc.set("content", new JSONArray());
        } else if (arr.isEmpty()) {
            JSONObject p = new JSONObject();
            p.set("type", "paragraph");
            JSONArray inner = new JSONArray();
            JSONObject text = new JSONObject();
            text.set("type", "text");
            text.set("text", "（文书内容为空）");
            inner.add(text);
            p.set("content", inner);
            arr.add(p);
        }
        fixHeadings(doc);
        // 标题兜底：首节点不是 heading 时补一个一级标题
        JSONArray arr = doc.getJSONArray("content");
        if (arr.isEmpty() || !"heading".equals(arr.getJSONObject(0).getStr("type"))) {
            JSONObject heading = new JSONObject();
            heading.set("type", "heading");
            JSONObject attrs = new JSONObject();
            attrs.set("level", 1);
            heading.set("attrs", attrs);
            JSONArray inner = new JSONArray();
            JSONObject text = new JSONObject();
            text.set("type", "text");
            text.set("text", title);
            inner.add(text);
            heading.set("content", inner);
            arr.add(0, heading);
        }
        return doc;
    }

    /** 递归修复 heading 节点缺失的 attrs.level */
    private void fixHeadings(Object node) {
        if (node instanceof JSONObject obj) {
            if ("heading".equals(obj.getStr("type"))) {
                Object attrs = obj.get("attrs");
                JSONObject attrsObj = attrs instanceof JSONObject a ? a : new JSONObject();
                obj.set("attrs", attrsObj);
                Integer level = attrsObj.getInt("level");
                if (level == null || level < 1 || level > 3) {
                    attrsObj.set("level", 2);
                }
            }
            for (String key : obj.keySet()) {
                fixHeadings(obj.get(key));
            }
        } else if (node instanceof JSONArray arr) {
            for (Object item : arr) {
                fixHeadings(item);
            }
        }
    }

    /**
     * 反幻觉清洗：遍历全部 text 节点，
     * 发现身份证号/手机号模式且该值未出现在上下文中时，替换为占位符并记录
     */
    private JSONObject sanitizeFabricatedValues(JSONObject doc, String contextText, List<String> fabricated) {
        JSONArray arr = doc.getJSONArray("content");
        if (arr != null) {
            for (Object item : arr) {
                sanitizeNode(item, contextText, fabricated);
            }
        }
        return doc;
    }

    private void sanitizeNode(Object node, String contextText, List<String> fabricated) {
        if (!(node instanceof JSONObject obj)) {
            if (node instanceof JSONArray arr) {
                for (Object item : arr) {
                    sanitizeNode(item, contextText, fabricated);
                }
            }
            return;
        }
        if ("text".equals(obj.getStr("type"))) {
            String text = obj.getStr("text", "");
            if (StrUtil.isNotBlank(text)) {
                String replaced = replaceFabricated(text, contextText, fabricated);
                if (!replaced.equals(text)) {
                    obj.set("text", replaced);
                }
            }
            return;
        }
        Object content = obj.get("content");
        if (content instanceof JSONArray arr) {
            for (Object item : arr) {
                sanitizeNode(item, contextText, fabricated);
            }
        }
    }

    private String replaceFabricated(String text, String contextText, List<String> fabricated) {
        Matcher idMatcher = ID_CARD_PATTERN.matcher(text);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (idMatcher.find()) {
            String value = idMatcher.group();
            if (!contextText.contains(value)) {
                fabricated.add("身份证号（" + value + "）");
                sb.append(text, last, idMatcher.start()).append("【待补充：身份证号码】");
            } else {
                sb.append(text, last, idMatcher.end());
            }
            last = idMatcher.end();
        }
        sb.append(text.substring(last));
        String afterId = sb.toString();

        Matcher phoneMatcher = PHONE_PATTERN.matcher(afterId);
        sb = new StringBuilder();
        last = 0;
        while (phoneMatcher.find()) {
            String value = phoneMatcher.group();
            // 命中的手机号可能已被身份证占位符覆盖部分（跳过占位符内部）
            String before = afterId.substring(Math.max(0, phoneMatcher.start() - 6), phoneMatcher.start());
            if (before.contains("待补充")) {
                sb.append(afterId, last, phoneMatcher.end());
            } else if (!contextText.contains(value)) {
                fabricated.add("手机号（" + value + "）");
                sb.append(afterId, last, phoneMatcher.start()).append("【待补充：联系方式】");
            } else {
                sb.append(afterId, last, phoneMatcher.end());
            }
            last = phoneMatcher.end();
        }
        sb.append(afterId.substring(last));
        return sb.toString();
    }

    /**
     * 对话式局部修改（V3.0 阶段六）：
     * LLM 按用户要求局部修改 → 结构归一化 → 反幻觉清洗（与生成链路同源）
     * LLM 不可用时直接抛异常（修改无法降级为骨架，由编排器转为失败提示）
     */
    @Override
    public DraftDocumentResult modify(String currentContentJson, String modifyQuery, CaseContextVO caseContext) {
        if (!llmService.isAvailable()) {
            throw new IllegalStateException("LLM 暂不可用，无法执行对话式修改");
        }
        String contextText = caseContext != null
                ? caseContext.toPromptText()
                : "（无案件档案，新信息仅能来自用户修改要求）";
        try {
            String userPrompt = PromptConstant.DOCUMENT_MODIFY_USER_TEMPLATE.formatted(
                    StrUtil.blankToDefault(currentContentJson, "{}"),
                    StrUtil.blankToDefault(modifyQuery, ""),
                    contextText);
            String raw = llmService.chat(PromptConstant.DOCUMENT_MODIFY_SYSTEM, userPrompt);
            String json = llmService.extractJson(raw);
            JSONObject obj = JSONUtil.parseObj(json);

            String changeSummary = obj.getStr("changeSummary");
            JSONObject contentObj = obj.getJSONObject("contentJson");
            List<String> targetSections = toStringList(obj.getJSONArray("targetSections"));

            // 结构归一化 + 反幻觉清洗（编造值替换为占位符）
            JSONObject normalized = normalizeContentJson(contentObj, extractTitleFromContent(contentObj, currentContentJson));
            List<String> fabricated = new ArrayList<>();
            JSONObject sanitized = sanitizeFabricatedValues(normalized, contextText, fabricated);

            log.info("[DocModify] 修改完成：targetSections={}, 清洗编造值={}, summary={}",
                    targetSections, fabricated.size(), changeSummary);
            return DraftDocumentResult.builder()
                    .title(extractTitleFromContent(contentObj, currentContentJson))
                    .contentJson(sanitized.toString())
                    .missingFields(new ArrayList<>())
                    .notes(StrUtil.blankToDefault(changeSummary,
                            targetSections.isEmpty() ? "按用户要求修改" : "修改章节：" + String.join("、", targetSections)))
                    .fabricatedValues(fabricated)
                    .build();
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.error("[DocModify] LLM 修改失败：{}", e.getMessage(), e);
            throw new IllegalStateException("文书修改失败：" + e.getMessage(), e);
        }
    }

    /** 从修改后的内容中提取一级标题，失败时回退原标题 */
    private String extractTitleFromContent(JSONObject contentObj, String currentContentJson) {
        try {
            JSONArray arr = contentObj != null ? contentObj.getJSONArray("content") : null;
            if (arr != null && !arr.isEmpty()) {
                JSONObject first = arr.getJSONObject(0);
                if ("heading".equals(first.getStr("type"))) {
                    String text = first.getJSONArray("content") != null
                            && !first.getJSONArray("content").isEmpty()
                            && first.getJSONArray("content").getJSONObject(0) != null
                            ? StrUtil.blankToDefault(first.getJSONArray("content").getJSONObject(0).getStr("text"), "")
                            : "";
                    if (StrUtil.isNotBlank(text)) {
                        return text;
                    }
                }
            }
        } catch (Exception ignore) {
            // 回退原标题
        }
        // 回退：当前文书的一级标题
        try {
            JSONObject cur = JSONUtil.parseObj(currentContentJson);
            JSONArray arr = cur.getJSONArray("content");
            if (arr != null && !arr.isEmpty()) {
                JSONObject first = arr.getJSONObject(0);
                if ("heading".equals(first.getStr("type"))) {
                    return StrUtil.blankToDefault(nodeTitle(first), "法律文书");
                }
            }
        } catch (Exception ignore) {
            // 最终回退
        }
        return "法律文书";
    }

    private String nodeTitle(JSONObject heading) {
        JSONArray inner = heading.getJSONArray("content");
        if (inner != null && !inner.isEmpty() && inner.getJSONObject(0) != null) {
            return inner.getJSONObject(0).getStr("text", "");
        }
        return "";
    }

    @Override
    public String buildSkeletonJson(String templateJson, String fieldSchema) {
        return buildSkeleton(templateJson, fieldSchema).getContentJson();
    }

    /**
     * 降级骨架：按模板章节生成纯占位符文档（LLM 不可用时保证功能闭环）
     */
    private DraftDocumentResult buildSkeleton(String templateJson, String fieldSchema) {
        JSONObject template;
        List<String> requiredKeys = new ArrayList<>();
        try {
            template = JSONUtil.parseObj(StrUtil.blankToDefault(templateJson, "{}"));
        } catch (Exception e) {
            template = new JSONObject();
        }
        // 解析 fieldSchema 中的 REQUIRED 字段 key
        try {
            JSONObject schema = JSONUtil.parseObj(StrUtil.blankToDefault(fieldSchema, "{}"));
            JSONArray fields = schema.getJSONArray("fields");
            if (fields != null) {
                for (Object f : fields) {
                    JSONObject field = (JSONObject) f;
                    if ("REQUIRED".equals(field.getStr("requiredLevel"))) {
                        requiredKeys.add(field.getStr("key"));
                    }
                }
            }
        } catch (Exception ignore) {
            // 字段解析失败时骨架仍可生成
        }

        String title = StrUtil.blankToDefault(template.getStr("title"), "法律文书");
        JSONArray content = new JSONArray();
        content.add(heading(1, title));

        JSONArray sections = template.getJSONArray("sections");
        if (sections != null) {
            for (Object s : sections) {
                JSONObject section = (JSONObject) s;
                String sectionTitle = section.getStr("title");
                content.add(heading(2, sectionTitle));
                String contentType = section.getStr("contentType", "PARAGRAPH");
                switch (contentType) {
                    case "FIELDS" -> content.add(paragraph("【待补充：请补充" + sectionTitle + "各项信息】"));
                    case "LIST" -> content.add(bulletPlaceholder(sectionTitle));
                    default -> content.add(paragraph("【待补充：" + sectionTitle + "内容】"));
                }
            }
        }

        JSONObject doc = new JSONObject();
        doc.set("type", "doc");
        doc.set("content", content);

        return DraftDocumentResult.builder()
                .title(title)
                .contentJson(doc.toString())
                .missingFields(requiredKeys)
                .notes("LLM 暂不可用，已生成模板骨架，请在编辑器中补充内容")
                .fabricatedValues(new ArrayList<>())
                .build();
    }

    private JSONObject heading(int level, String text) {
        JSONObject h = new JSONObject();
        h.set("type", "heading");
        JSONObject attrs = new JSONObject();
        attrs.set("level", level);
        h.set("attrs", attrs);
        h.set("content", textNode(text));
        return h;
    }

    private JSONObject paragraph(String text) {
        JSONObject p = new JSONObject();
        p.set("type", "paragraph");
        p.set("content", textNode(text));
        return p;
    }

    private JSONArray textNode(String text) {
        JSONArray arr = new JSONArray();
        JSONObject t = new JSONObject();
        t.set("type", "text");
        t.set("text", text);
        arr.add(t);
        return arr;
    }

    private JSONObject bulletPlaceholder(String sectionTitle) {
        JSONObject list = new JSONObject();
        list.set("type", "bulletList");
        JSONArray items = new JSONArray();
        JSONObject item = new JSONObject();
        item.set("type", "listItem");
        item.set("content", textNode("【待补充：请补充" + sectionTitle + "条目】"));
        items.add(item);
        list.set("content", items);
        return list;
    }

    private List<String> toStringList(JSONArray arr) {
        List<String> list = new ArrayList<>();
        if (arr == null) {
            return list;
        }
        for (Object o : arr) {
            if (o != null && StrUtil.isNotBlank(o.toString())) {
                list.add(o.toString());
            }
        }
        return list;
    }
}
