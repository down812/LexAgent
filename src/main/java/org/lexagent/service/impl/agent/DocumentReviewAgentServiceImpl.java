package org.lexagent.service.impl.agent;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.lexagent.constants.PromptConstant;
import org.lexagent.model.vo.CaseContextVO;
import org.lexagent.model.vo.ReviewResult;
import org.lexagent.service.LlmService;
import org.lexagent.service.agent.DocumentReviewAgentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Document Review Agent 实现（V3.0）
 * <p>
 * 双重审核（与法律咨询 Reviewer 同思路）：
 * 1. 算法预检（不依赖 LLM，稳定可复现）：
 *    - 章节结构完整性：模板章节标题是否在文书中出现
 *    - 编造值检测：身份证号/手机号模式且上下文中不存在的值 → HIGH
 *    - 占位符规范性：声明缺失字段却无占位符 / 未声明缺失却大量占位符
 *    - 风险表述：绝对化/承诺性表达
 * 2. LLM 深度审核：事实一致性、法律依据真实性、表达规范性
 */
@Slf4j
@Service
public class DocumentReviewAgentServiceImpl implements DocumentReviewAgentService {

    @Autowired
    private LlmService llmService;

    /** 绝对化/承诺性表述黑名单（与 ReviewerAgentServiceImpl 保持同源口径） */
    private static final String[] RISK_EXPRESSIONS = {
            "一定胜诉", "必定胜诉", "绝对胜诉", "一定败诉", "必定败诉",
            "一定违法", "必定违法", "绝对违法", "一定合法", "必定合法",
            "一定获得赔偿", "必定获得赔偿", "一定能", "必定能", "绝对能",
            "保证", "承诺", "百分之百"
    };

    private static final Pattern ID_CARD_PATTERN = Pattern.compile("\\d{17}[\\dXx]");
    private static final Pattern PHONE_PATTERN = Pattern.compile("1[3-9]\\d{9}");

    /** 占位符标记 */
    private static final String PLACEHOLDER_MARK = "【待补充";

    @Override
    public ReviewResult review(String documentType, String templateJson, String contentJson,
                               List<String> missingFields, CaseContextVO caseContext) {
        log.info("[DocReview] 开始审核：type={}, content长度={}, declaredMissing={}",
                documentType, StrUtil.length(contentJson),
                missingFields != null ? missingFields.size() : 0);
        long start = System.currentTimeMillis();

        String contextText = caseContext != null ? caseContext.toPromptText() : "";
        String documentText = extractDocumentText(contentJson);

        // ========== 1. 算法预检 ==========
        List<ReviewResult.ReviewIssue> algorithmIssues = new ArrayList<>();
        checkStructure(templateJson, documentText, algorithmIssues);
        checkFabrication(documentText, contextText, algorithmIssues);
        checkPlaceholder(missingFields, documentText, algorithmIssues);
        checkRiskExpression(documentText, algorithmIssues);

        // ========== 2. LLM 深度审核 ==========
        ReviewResult llmResult = null;
        if (llmService.isAvailable()) {
            llmResult = llmReview(documentType, templateJson, contextText, contentJson, missingFields);
        } else {
            log.warn("[DocReview] LLM 不可用，仅使用算法预检结果");
        }

        // ========== 3. 综合结果 ==========
        ReviewResult finalResult = mergeResults(algorithmIssues, llmResult);
        log.info("[DocReview] 审核完成：passed={}, confidence={}, 耗时={}ms",
                finalResult.getPassed(), finalResult.getConfidenceScore(),
                System.currentTimeMillis() - start);
        return finalResult;
    }

    /** 从 Tiptap JSON 提取全部正文文本 */
    private String extractDocumentText(String contentJson) {
        if (StrUtil.isBlank(contentJson)) {
            return "";
        }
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

    /** 算法预检1：章节结构完整性 */
    private void checkStructure(String templateJson, String documentText,
                                List<ReviewResult.ReviewIssue> issues) {
        if (StrUtil.isBlank(templateJson)) {
            return;
        }
        try {
            JSONArray sections = JSONUtil.parseObj(templateJson).getJSONArray("sections");
            if (sections == null) {
                return;
            }
            List<String> missingSections = new ArrayList<>();
            for (Object s : sections) {
                JSONObject section = (JSONObject) s;
                String title = section.getStr("title");
                if (StrUtil.isNotBlank(title) && !documentText.contains(title)) {
                    missingSections.add(title);
                }
            }
            if (!missingSections.isEmpty()) {
                issues.add(ReviewResult.ReviewIssue.builder()
                        .type("STRUCTURE")
                        .severity("MEDIUM")
                        .description("文书缺少模板要求的章节：" + String.join("、", missingSections))
                        .suggestion("补充缺失章节，保持与模板结构一致")
                        .build());
            }
        } catch (Exception e) {
            log.warn("[DocReview] 模板结构解析失败，跳过结构检查：{}", e.getMessage());
        }
    }

    /** 算法预检2：编造值检测（身份证号/手机号不在上下文中 → HIGH） */
    private void checkFabrication(String documentText, String contextText,
                                  List<ReviewResult.ReviewIssue> issues) {
        List<String> fabricated = new ArrayList<>();
        Matcher idMatcher = ID_CARD_PATTERN.matcher(documentText);
        while (idMatcher.find()) {
            String value = idMatcher.group();
            if (StrUtil.isBlank(contextText) || !contextText.contains(value)) {
                fabricated.add("身份证号（" + value + "）");
            }
        }
        Matcher phoneMatcher = PHONE_PATTERN.matcher(documentText);
        while (phoneMatcher.find()) {
            String value = phoneMatcher.group();
            if (StrUtil.isBlank(contextText) || !contextText.contains(value)) {
                fabricated.add("手机号（" + value + "）");
            }
        }
        if (!fabricated.isEmpty()) {
            issues.add(ReviewResult.ReviewIssue.builder()
                    .type("FACT")
                    .severity("HIGH")
                    .description("文书中出现案件上下文不存在的具体信息，疑似编造："
                            + String.join("、", fabricated))
                    .suggestion("将编造信息替换为【待补充：…】占位符，向用户核实后填写")
                    .build());
        }
    }

    /** 算法预检3：占位符规范性 */
    private void checkPlaceholder(List<String> missingFields, String documentText,
                                  List<ReviewResult.ReviewIssue> issues) {
        int placeholderCount = countPlaceholders(documentText);
        boolean hasDeclaredMissing = missingFields != null && !missingFields.isEmpty();
        if (hasDeclaredMissing && placeholderCount == 0) {
            issues.add(ReviewResult.ReviewIssue.builder()
                    .type("PLACEHOLDER")
                    .severity("MEDIUM")
                    .description("起草时声明存在缺失字段（" + String.join("、", missingFields)
                            + "），但文书中没有任何【待补充】占位符，对应位置可能被留空或编造")
                    .suggestion("在缺失字段对应位置补写【待补充：字段含义】占位符")
                    .build());
        }
        if (!hasDeclaredMissing && placeholderCount > 3) {
            issues.add(ReviewResult.ReviewIssue.builder()
                    .type("PLACEHOLDER")
                    .severity("LOW")
                    .description("文书含 " + placeholderCount + " 处【待补充】占位符但未声明缺失字段")
                    .suggestion("确认占位符位置是否需要向用户追问补充")
                    .build());
        }
    }

    private int countPlaceholders(String documentText) {
        int count = 0;
        int idx = 0;
        while ((idx = documentText.indexOf(PLACEHOLDER_MARK, idx)) >= 0) {
            count++;
            idx += PLACEHOLDER_MARK.length();
        }
        return count;
    }

    /** 算法预检4：风险表述 */
    private void checkRiskExpression(String documentText, List<ReviewResult.ReviewIssue> issues) {
        List<String> found = new ArrayList<>();
        for (String expr : RISK_EXPRESSIONS) {
            if (documentText.contains(expr)) {
                found.add(expr);
            }
        }
        if (!found.isEmpty()) {
            issues.add(ReviewResult.ReviewIssue.builder()
                    .type("RISK")
                    .severity("MEDIUM")
                    .description("文书中使用了绝对化/承诺性表述：" + String.join("、", found))
                    .suggestion("改为审慎表达，法律文书不应包含结果承诺")
                    .build());
        }
    }

    /** LLM 深度审核 */
    private ReviewResult llmReview(String documentType, String templateJson, String contextText,
                                   String contentJson, List<String> missingFields) {
        try {
            String userPrompt = PromptConstant.DOCUMENT_REVIEW_USER_TEMPLATE.formatted(
                    StrUtil.blankToDefault(documentType, ""),
                    StrUtil.blankToDefault(templateJson, "{}"),
                    StrUtil.isBlank(contextText) ? "（无案件档案）" : contextText,
                    StrUtil.blankToDefault(contentJson, "{}"),
                    missingFields == null || missingFields.isEmpty()
                            ? "（无）" : String.join("、", missingFields));
            String raw = llmService.chat(PromptConstant.DOCUMENT_REVIEW_SYSTEM, userPrompt);
            String json = llmService.extractJson(raw);
            ReviewResult result = JSONUtil.toBean(json, ReviewResult.class);
            log.info("[DocReview] LLM 审核：passed={}, confidence={}, issues={}",
                    result.getPassed(), result.getConfidenceScore(),
                    result.getIssues() != null ? result.getIssues().size() : 0);
            return result;
        } catch (Exception e) {
            log.warn("[DocReview] LLM 审核失败，仅使用算法预检结果：{}", e.getMessage());
            return null;
        }
    }

    /** 综合算法预检与 LLM 审核结果（口径与 ReviewerAgentServiceImpl 一致） */
    private ReviewResult mergeResults(List<ReviewResult.ReviewIssue> algorithmIssues,
                                      ReviewResult llmResult) {
        List<ReviewResult.ReviewIssue> allIssues = new ArrayList<>(algorithmIssues);
        if (llmResult != null && llmResult.getIssues() != null) {
            Set<String> existing = new HashSet<>();
            for (ReviewResult.ReviewIssue i : allIssues) {
                existing.add(i.getType() + "|" + i.getDescription());
            }
            for (ReviewResult.ReviewIssue i : llmResult.getIssues()) {
                String key = i.getType() + "|" + i.getDescription();
                if (!existing.contains(key)) {
                    allIssues.add(i);
                }
            }
        }

        boolean hasHigh = allIssues.stream().anyMatch(i -> "HIGH".equals(i.getSeverity()));

        int score = 85;
        for (ReviewResult.ReviewIssue issue : allIssues) {
            switch (StrUtil.blankToDefault(issue.getSeverity(), "LOW")) {
                case "HIGH" -> score -= 15;
                case "MEDIUM" -> score -= 5;
                default -> score -= 2;
            }
        }
        if (llmResult != null && llmResult.getConfidenceScore() != null) {
            score = (int) Math.round(score * 0.7 + llmResult.getConfidenceScore() * 0.3);
        }
        score = Math.max(0, Math.min(100, score));

        boolean passed = !hasHigh && score >= 60;
        String overallComment = llmResult != null && StrUtil.isNotBlank(llmResult.getOverallComment())
                ? llmResult.getOverallComment()
                : (passed ? "文书审核通过" : "文书审核未完全通过，存在需要修正的问题");

        return ReviewResult.builder()
                .passed(passed)
                .issues(allIssues)
                .overallComment(overallComment)
                .confidenceScore(score)
                .build();
    }
}
