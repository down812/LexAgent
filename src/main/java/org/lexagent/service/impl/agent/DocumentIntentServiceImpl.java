package org.lexagent.service.impl.agent;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.lexagent.constants.PromptConstant;
import org.lexagent.model.entity.DocumentType;
import org.lexagent.model.vo.DocumentIntentResult;
import org.lexagent.service.DocumentTypeService;
import org.lexagent.service.LlmService;
import org.lexagent.service.agent.DocumentIntentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 文书意图识别实现（V3.0 管理员自定义模板支持）
 * <p>
 * 两级识别策略：
 * 1. 规则初筛：文书类型关键词来自 document_types 字典（管理员维护），零 LLM 延迟、稳定可复现
 * 2. LLM 兜底：支持类型清单与说明由字典动态拼装进提示词——管理员新增类型后立即生效
 * 普通法律咨询必须返回 matched=false，防止误触发文书流程（验收 21.4.8）。
 */
@Slf4j
@Service
public class DocumentIntentServiceImpl implements DocumentIntentService {

    @Autowired
    private LlmService llmService;

    @Autowired
    private DocumentTypeService documentTypeService;

    /** 生成类动词（命中类型关键词时需同时命中动词，或输入本身就是"写XX申请书"式短语） */
    private static final String[] GENERATION_VERBS = {
            "写", "起草", "生成", "帮我", "准备", "出一份", "来一份", "拟", "我要申请",
            "我要起诉", "我要答辩", "申请仲裁", "提起诉讼", "给我做", "帮我做"
    };

    /** 明确非生成意图的否定词（"什么是仲裁申请书"属于咨询） */
    private static final String[] NEGATION_WORDS = {"什么是", "是什么", "介绍", "区别", "含义"};

    @Override
    public DocumentIntentResult recognize(String userQuery) {
        String q = StrUtil.blankToDefault(userQuery, "").trim();
        if (q.isEmpty()) {
            return unmatched("输入为空");
        }

        // ========== 1. 规则初筛：关键词表来自类型字典（按声明顺序优先命中） ==========
        Map<String, DocumentType> keywordIndex = buildKeywordIndex();
        DocumentType matchedType = null;
        for (Map.Entry<String, DocumentType> e : keywordIndex.entrySet()) {
            if (q.contains(e.getKey())) {
                matchedType = e.getValue();
                break;
            }
        }
        if (matchedType != null) {
            boolean negated = false;
            for (String neg : NEGATION_WORDS) {
                if (q.contains(neg)) {
                    negated = true;
                    break;
                }
            }
            boolean hasVerb = false;
            for (String verb : GENERATION_VERBS) {
                if (q.contains(verb)) {
                    hasVerb = true;
                    break;
                }
            }
            if (!negated) {
                if (hasVerb) {
                    return DocumentIntentResult.builder()
                            .matched(true).documentType(matchedType.getTypeCode())
                            .documentName(matchedType.getTypeName())
                            .confidence(95).reason("命中文书类型关键词与生成动词").by("RULE")
                            .build();
                }
                // 输入以类型名词为主的短语（如"劳动仲裁申请书"）也视为生成意图
                if (q.length() <= 30) {
                    return DocumentIntentResult.builder()
                            .matched(true).documentType(matchedType.getTypeCode())
                            .documentName(matchedType.getTypeName())
                            .confidence(85).reason("输入为文书类型短语").by("RULE")
                            .build();
                }
                // 长文本提及类型但无生成动词 → 交由 LLM 判断
            }
        }

        // ========== 2. LLM 兜底：类型清单动态拼装 ==========
        if (llmService.isAvailable()) {
            try {
                String systemPrompt = buildSystemPrompt();
                String raw = llmService.chat(systemPrompt,
                        PromptConstant.DOCUMENT_INTENT_USER_TEMPLATE.formatted(q));
                String json = llmService.extractJson(raw);
                JSONObject obj = JSONUtil.parseObj(json);
                boolean matched = Boolean.TRUE.equals(obj.getBool("matched", false));
                DocumentIntentResult result = DocumentIntentResult.builder()
                        .matched(matched)
                        .documentType(obj.getStr("documentType"))
                        .documentName(obj.getStr("documentName"))
                        .confidence(obj.getInt("confidence", 60))
                        .reason(obj.getStr("reason"))
                        .by("LLM")
                        .build();
                // 支持类型校验：LLM 返回不在字典启用清单中的类型一律视为未命中
                if (matched && !documentTypeService.isTypeEnabled(result.getDocumentType())) {
                    log.info("[DocIntent] LLM 识别类型[{}]不在启用清单，视为未命中", result.getDocumentType());
                    return unmatched(StrUtil.blankToDefault(result.getReason(), "文书类型暂不支持"));
                }
                log.info("[DocIntent] LLM 识别：matched={}, type={}, confidence={}",
                        matched, result.getDocumentType(), result.getConfidence());
                return result;
            } catch (Exception e) {
                log.warn("[DocIntent] LLM 意图识别失败：{}", e.getMessage());
            }
        }

        return unmatched("未识别到文书生成意图");
    }

    /**
     * 构建类型关键词索引：字典 intent_keywords 逗号拆分 → 关键词到类型的映射。
     * 使用 LinkedHashMap 保持字典 sort 顺序（越靠前越优先命中）。
     */
    private Map<String, DocumentType> buildKeywordIndex() {
        Map<String, DocumentType> index = new LinkedHashMap<>();
        List<DocumentType> types = documentTypeService.listEnabled();
        for (DocumentType type : types) {
            String keywords = type.getIntentKeywords();
            if (StrUtil.isBlank(keywords)) {
                // 未配关键词的类型：按名称作为关键词兜底
                if (StrUtil.isNotBlank(type.getTypeName())) {
                    index.putIfAbsent(type.getTypeName(), type);
                }
                continue;
            }
            for (String kw : keywords.split("[,，]")) {
                String k = kw.trim();
                if (StrUtil.isNotBlank(k)) {
                    index.putIfAbsent(k, type);
                }
            }
        }
        return index;
    }

    /**
     * 动态拼装 LLM 意图识别系统提示词：头部 + 类型清单（编码：名称（说明））+ 判断规则
     */
    private String buildSystemPrompt() {
        StringBuilder types = new StringBuilder();
        List<DocumentType> enabled = documentTypeService.listEnabled();
        for (DocumentType type : enabled) {
            types.append("- ").append(type.getTypeCode()).append("：")
                    .append(type.getTypeName());
            if (StrUtil.isNotBlank(type.getDescription())) {
                types.append("（").append(StrUtil.sub(type.getDescription(), 0, 80)).append("）");
            }
            types.append("\n");
        }
        if (types.length() == 0) {
            types.append("- （暂无可用文书类型）\n");
        }
        return PromptConstant.DOCUMENT_INTENT_SYSTEM_HEADER.formatted(types.toString())
                + PromptConstant.DOCUMENT_INTENT_SYSTEM_RULES;
    }

    private DocumentIntentResult unmatched(String reason) {
        return DocumentIntentResult.builder()
                .matched(false).confidence(0).reason(reason).by("RULE")
                .build();
    }
}
