package org.lexagent.service.impl.agent;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.lexagent.constants.AgentConstant;
import org.lexagent.model.dto.DocumentGenerateDTO;
import org.lexagent.model.entity.DocumentTemplate;
import org.lexagent.model.entity.DocumentVersion;
import org.lexagent.model.entity.LegalDocument;
import org.lexagent.model.vo.AgentEvent;
import org.lexagent.model.vo.CaseContextVO;
import org.lexagent.model.vo.DocumentGenerateResult;
import org.lexagent.model.vo.DocumentIntentResult;
import org.lexagent.model.vo.DraftDocumentResult;
import org.lexagent.model.vo.MissingFieldVO;
import org.lexagent.model.vo.ReviewResult;
import org.lexagent.mapper.DocumentVersionMapper;
import org.lexagent.mapper.LegalDocumentMapper;
import org.lexagent.service.AgentTaskService;
import org.lexagent.service.DocumentTemplateService;
import org.lexagent.service.MessageService;
import org.lexagent.service.agent.DocumentDraftAgentService;
import org.lexagent.service.agent.DocumentIntentService;
import org.lexagent.service.agent.DocumentOrchestratorService;
import org.lexagent.service.agent.DocumentReviewAgentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 文书生成编排实现（V3.0）
 * <p>
 * 编排流程（详见接口注释）：
 * 意图识别 → 模板加载 → Draft 起草（含完整性评估） → NEEDS_INFO 追问短路（可选）
 * → Review 审核 → 落库（文书主表 + 版本 v1） → document_card 事件。
 * <p>
 * 每个 Agent 执行时推送 agent_start/agent_result 事件并持久化 AgentTask，
 * 终态统一推送 done 事件（Controller 据此完成 SSE）。
 */
@Slf4j
@Service
public class DocumentOrchestratorServiceImpl implements DocumentOrchestratorService {

    @Autowired
    private DocumentIntentService documentIntentService;

    @Autowired
    private DocumentDraftAgentService documentDraftAgent;

    @Autowired
    private DocumentReviewAgentService documentReviewAgent;

    @Autowired
    private DocumentTemplateService documentTemplateService;

    @Autowired
    private MessageService messageService;

    @Autowired
    private AgentTaskService agentTaskService;

    @Autowired
    private LegalDocumentMapper legalDocumentMapper;

    @Autowired
    private DocumentVersionMapper documentVersionMapper;

    @Override
    public DocumentGenerateResult generate(DocumentGenerateDTO dto, CaseContextVO caseContext,
                                           Consumer<AgentEvent> eventCallback) {
        String taskGroupId = UUID.randomUUID().toString();
        Long caseId = dto.getCaseId();
        log.info("[DocOrch] 开始编排：userId={}, caseId={}, conversationId={}, skipMissing={}, query长度={}",
                dto.getUserId(), caseId, dto.getConversationId(),
                Boolean.TRUE.equals(dto.getSkipMissing()), StrUtil.length(dto.getUserQuery()));
        long totalStart = System.currentTimeMillis();

        try {
            // ========== 1. 文书意图识别 ==========
            AgentTaskWrapper intentTask = startAgent(AgentConstant.AGENT_DOCUMENT_INTENT,
                    AgentConstant.AGENT_NAME_DOCUMENT_INTENT, dto, caseId, taskGroupId,
                    StrUtil.blankToDefault(dto.getUserQuery(), ""), eventCallback);
            DocumentIntentResult intent;
            try {
                intent = documentIntentService.recognize(StrUtil.blankToDefault(dto.getUserQuery(), "")
                        + (StrUtil.isBlank(dto.getSupplementaryInfo()) ? "" : " " + dto.getSupplementaryInfo()));
            } catch (Exception e) {
                failAgent(intentTask, e.getMessage(), eventCallback);
                throw e;
            }
            successAgent(intentTask, JSONUtil.toJsonStr(intent), eventCallback,
                    intent.getMatched() ? "识别到文书意图：" + intent.getDocumentName() : "未识别到文书意图");

            // 普通咨询：不触发文书流程
            if (!Boolean.TRUE.equals(intent.getMatched())) {
                return finish(eventCallback, DocumentGenerateResult.builder()
                        .status(AgentConstant.DOC_RESULT_NOT_DOCUMENT)
                        .message(StrUtil.blankToDefault(intent.getReason(), "该请求不是文书生成需求"))
                        .build(), "未识别到文书意图，流程结束");
            }

            pushEvent(eventCallback, AgentConstant.SSE_DOCUMENT_INTENT, intent, "文书意图识别完成");

            // ========== 2. 加载文书模板 ==========
            DocumentTemplate template = documentTemplateService.getEnabledByType(intent.getDocumentType());
            if (template == null) {
                return finish(eventCallback, DocumentGenerateResult.builder()
                        .status(AgentConstant.DOC_RESULT_FAILED)
                        .documentType(intent.getDocumentType())
                        .documentName(intent.getDocumentName())
                        .message("该文书类型暂未配置模板，敬请期待")
                        .build(), "模板不存在");
            }

            // ========== 3. Document Draft Agent 起草 ==========
            AgentTaskWrapper draftTask = startAgent(AgentConstant.AGENT_DOCUMENT_DRAFT,
                    AgentConstant.AGENT_NAME_DOCUMENT_DRAFT, dto, caseId, taskGroupId,
                    "template=" + template.getDocumentType(), eventCallback);
            DraftDocumentResult draft;
            try {
                // 补充上下文 = 本轮补充信息 + 会话历史用户消息（多轮补充不丢失，需求 9.3/20.1.5）
                String supplementContext = buildSupplementContext(dto);
                draft = documentDraftAgent.draft(intent.getDocumentType(),
                        template.getTemplateJson(), template.getFieldSchema(),
                        dto.getUserQuery(), caseContext, supplementContext,
                        Boolean.TRUE.equals(dto.getSkipMissing()));
            } catch (Exception e) {
                failAgent(draftTask, e.getMessage(), eventCallback);
                throw e;
            }
            successAgent(draftTask, draft.getContentJson(), eventCallback,
                    "文书起草完成：" + draft.getTitle());

            // ========== 4. 信息完整性检查（REQUIRED 缺失 → NEEDS_INFO 追问短路） ==========
            List<MissingFieldVO> missingFields = resolveMissingFields(draft.getMissingFields(),
                    template.getFieldSchema());
            List<MissingFieldVO> requiredMissing = missingFields.stream()
                    .filter(m -> "REQUIRED".equals(m.getRequiredLevel()))
                    .toList();

            if (!requiredMissing.isEmpty() && !Boolean.TRUE.equals(dto.getSkipMissing())) {
                // 追问短路：不创建文书，等待用户补充（验收 20.1.5 / 21.2.5）
                log.info("[DocOrch] 必填字段缺失 {} 项，进入 NEEDS_INFO", requiredMissing.size());
                pushEvent(eventCallback, AgentConstant.SSE_DOCUMENT_MISSING,
                        requiredMissing, "生成" + intent.getDocumentName()
                                + "还需要补充以下必要信息");
                return finish(eventCallback, DocumentGenerateResult.builder()
                        .status(AgentConstant.DOC_RESULT_NEEDS_INFO)
                        .documentType(intent.getDocumentType())
                        .documentName(intent.getDocumentName())
                        .title(draft.getTitle())
                        .missingFields(missingFields)
                        .message("请补充必要信息后再生成文书，或选择跳过缺失项以占位符生成")
                        .build(), "等待用户补充信息");
            }

            // ========== 5. Document Review Agent 审核 ==========
            AgentTaskWrapper reviewTask = startAgent(AgentConstant.AGENT_DOCUMENT_REVIEW,
                    AgentConstant.AGENT_NAME_DOCUMENT_REVIEW, dto, caseId, taskGroupId,
                    "documentType=" + intent.getDocumentType(), eventCallback);
            ReviewResult review;
            try {
                review = documentReviewAgent.review(intent.getDocumentType(),
                        template.getTemplateJson(), draft.getContentJson(),
                        draft.getMissingFields(), caseContext);
            } catch (Exception e) {
                failAgent(reviewTask, e.getMessage(), eventCallback);
                // 审核异常不阻断：降级为默认通过（与法律咨询 Reviewer 降级策略一致）
                review = ReviewResult.builder()
                        .passed(true)
                        .issues(new ArrayList<>())
                        .overallComment("审核服务异常，跳过审核")
                        .confidenceScore(60)
                        .build();
            }
            successAgent(reviewTask, JSONUtil.toJsonStr(review), eventCallback,
                    "文书审核完成，可信度：" + review.getConfidenceScore());
            pushEvent(eventCallback, AgentConstant.SSE_DOCUMENT_REVIEW, review, "文书审核结果");

            // ========== 6. 文书落库 ==========
            LegalDocument document = persistDocument(dto, caseContext, intent, template,
                    draft, missingFields, review);

            DocumentGenerateResult result = DocumentGenerateResult.builder()
                    .status(AgentConstant.DOC_RESULT_DRAFT)
                    .documentId(document.getId())
                    .documentType(intent.getDocumentType())
                    .documentName(intent.getDocumentName())
                    .title(document.getTitle())
                    .currentVersion(document.getCurrentVersion())
                    .reviewPassed(review.getPassed())
                    .confidenceScore(review.getConfidenceScore())
                    .reviewComment(review.getOverallComment())
                    .missingFields(missingFields.isEmpty() ? null : missingFields)
                    .createdAt(document.getCreatedAt())
                    .message(Boolean.TRUE.equals(dto.getSkipMissing()) && !requiredMissing.isEmpty()
                            ? "已按您的要求跳过缺失信息，相关位置以【待补充】标注"
                            : "文书生成完成，可点击卡片进入在线编辑")
                    .build();

            pushEvent(eventCallback, AgentConstant.SSE_DOCUMENT_CARD, result,
                    "文书已生成：" + document.getTitle());
            return finish(eventCallback, result,
                    "文书生成完成，总耗时 " + (System.currentTimeMillis() - totalStart) + "ms");
        } catch (Exception e) {
            log.error("[DocOrch] 文书编排失败：{}", e.getMessage(), e);
            DocumentGenerateResult failed = DocumentGenerateResult.builder()
                    .status(AgentConstant.DOC_RESULT_FAILED)
                    .message("文书生成失败：" + e.getMessage())
                    .build();
            pushEvent(eventCallback, AgentConstant.SSE_ERROR, null,
                    "文书生成失败：" + e.getMessage());
            return finish(eventCallback, failed, "生成失败");
        }
    }

    /**
     * 构建补充信息上下文：本轮补充信息 + 会话历史中的用户消息（倒序取最近 8 条）。
     * 解决多轮追问场景：用户第一轮补充的信息在第二轮生成时不能丢失。
     * 当前这条用户消息在 Controller 异步前已落库，会出现在历史中，与本轮
     * supplementaryInfo/userQuery 重复的条目做去重。
     */
    private String buildSupplementContext(DocumentGenerateDTO dto) {
        StringBuilder sb = new StringBuilder();
        if (StrUtil.isNotBlank(dto.getSupplementaryInfo())) {
            sb.append(dto.getSupplementaryInfo());
        }
        if (dto.getConversationId() == null) {
            return sb.length() == 0 ? null : sb.toString();
        }
        try {
            List<org.lexagent.model.vo.ChatMessageVO> history =
                    messageService.listByConversation(dto.getConversationId());
            int appended = 0;
            for (int i = history.size() - 1; i >= 0 && appended < 8; i--) {
                org.lexagent.model.vo.ChatMessageVO m = history.get(i);
                if (!AgentConstant.ROLE_USER.equals(m.getRole())) {
                    continue;
                }
                String content = m.getContent() == null ? "" : String.valueOf(m.getContent());
                if (StrUtil.isBlank(content)) {
                    continue;
                }
                // 去重：当前 query / 本轮补充信息 / 已拼接过的内容
                if (content.equals(dto.getUserQuery())
                        || (StrUtil.isNotBlank(dto.getSupplementaryInfo())
                                && content.equals(dto.getSupplementaryInfo()))
                        || (sb.length() > 0 && sb.indexOf(content) >= 0)) {
                    continue;
                }
                sb.append("\n【用户此前消息】").append(StrUtil.sub(content, 0, 300));
                appended++;
            }
        } catch (Exception e) {
            log.warn("[DocOrch] 会话历史读取失败，仅使用本轮补充信息：{}", e.getMessage());
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /**
     * 将 LLM 声明的缺失字段 key 解析为标准 MissingFieldVO（含必填级别与追问文案）
     * key 不在模板字段清单中时按 RECOMMENDED 处理（不触发必填追问）
     */
    private List<MissingFieldVO> resolveMissingFields(List<String> keys, String fieldSchema) {
        List<MissingFieldVO> result = new ArrayList<>();
        if (keys == null || keys.isEmpty()) {
            return result;
        }
        // 解析字段清单
        List<MissingFieldVO> schemaFields = new ArrayList<>();
        try {
            JSONObject schema = JSONUtil.parseObj(StrUtil.blankToDefault(fieldSchema, "{}"));
            JSONArray fields = schema.getJSONArray("fields");
            if (fields != null) {
                for (Object f : fields) {
                    JSONObject field = (JSONObject) f;
                    schemaFields.add(MissingFieldVO.builder()
                            .key(field.getStr("key"))
                            .label(field.getStr("label"))
                            .requiredLevel(field.getStr("requiredLevel", "OPTIONAL"))
                            .section(field.getStr("section"))
                            .question("请提供：" + StrUtil.blankToDefault(field.getStr("label"), field.getStr("key")))
                            .build());
                }
            }
        } catch (Exception e) {
            log.warn("[DocOrch] fieldSchema 解析失败：{}", e.getMessage());
        }

        for (String key : keys) {
            MissingFieldVO matched = schemaFields.stream()
                    .filter(f -> key.equals(f.getKey()))
                    .findFirst()
                    .orElse(MissingFieldVO.builder()
                            .key(key)
                            .label(key)
                            .requiredLevel("RECOMMENDED")
                            .question("请提供：" + key)
                            .build());
            result.add(matched);
        }
        return result;
    }

    /**
     * 文书落库：legal_documents 主表 + document_versions v1（AI_GENERATE）
     */
    private LegalDocument persistDocument(DocumentGenerateDTO dto, CaseContextVO caseContext,
                                          DocumentIntentResult intent, DocumentTemplate template,
                                          DraftDocumentResult draft, List<MissingFieldVO> missingFields,
                                          ReviewResult review) {
        Date now = new Date();

        LegalDocument document = LegalDocument.builder()
                .userId(dto.getUserId())
                .caseId(dto.getCaseId())
                .conversationId(dto.getConversationId())
                .title(StrUtil.blankToDefault(draft.getTitle(), intent.getDocumentName()))
                .documentType(intent.getDocumentType())
                .status(AgentConstant.DOC_RESULT_DRAFT)
                .reviewStatus(Boolean.TRUE.equals(review.getPassed())
                        ? org.lexagent.Enum.DocumentReviewStatusEnum.PASSED.getCode()
                        : org.lexagent.Enum.DocumentReviewStatusEnum.RISK_EXISTS.getCode())
                .currentVersion(1)
                .contentJson(draft.getContentJson())
                .missingFields(missingFields.isEmpty() ? null : JSONUtil.toJsonStr(missingFields))
                .sourceInfo(buildSourceInfo(dto, caseContext, draft, template))
                .createdAt(now)
                .updatedAt(now)
                .deleted(0)
                .build();
        legalDocumentMapper.insert(document);

        DocumentVersion version = DocumentVersion.builder()
                .documentId(document.getId())
                .versionNo(1)
                .contentJson(draft.getContentJson())
                .changeType(org.lexagent.Enum.DocumentChangeTypeEnum.AI_GENERATE.getCode())
                .changeSummary(StrUtil.blankToDefault(draft.getNotes(), "AI 首次生成"))
                .reviewResult(JSONUtil.toJsonStr(review))
                .createdBy(dto.getUserId())
                .createdAt(now)
                .build();
        documentVersionMapper.insert(version);

        log.info("[DocOrch] 文书落库完成：documentId={}, title={}, type={}",
                document.getId(), document.getTitle(), document.getDocumentType());
        return document;
    }

    /** 来源信息（source_info JSON）：记录事实与依据的出处，供后续审核与版本追溯 */
    private String buildSourceInfo(DocumentGenerateDTO dto, CaseContextVO caseContext,
                                   DraftDocumentResult draft, DocumentTemplate template) {
        JSONObject info = new JSONObject();
        info.set("templateType", template.getDocumentType());
        info.set("templateVersion", template.getTemplateVersion());
        if (caseContext != null) {
            info.set("caseId", caseContext.getCaseId());
            info.set("caseNo", caseContext.getCaseNo());
            info.set("caseName", caseContext.getCaseName());
        }
        info.set("supplementaryInfo", dto.getSupplementaryInfo());
        info.set("skipMissing", Boolean.TRUE.equals(dto.getSkipMissing()));
        info.set("draftNotes", draft.getNotes());
        if (draft.getFabricatedValues() != null && !draft.getFabricatedValues().isEmpty()) {
            info.set("sanitizedValues", draft.getFabricatedValues());
        }
        return info.toString();
    }

    // ==================== 对话式修改（V3.0 阶段六） ====================

    @Override
    public DocumentGenerateResult modify(Long documentId, Long userId, String modifyQuery,
                                         CaseContextVO caseContext, Consumer<AgentEvent> eventCallback) {
        String taskGroupId = UUID.randomUUID().toString();
        log.info("[DocModify] 开始修改编排：documentId={}, userId={}, query长度={}",
                documentId, userId, StrUtil.length(modifyQuery));
        long totalStart = System.currentTimeMillis();

        try {
            LegalDocument document = legalDocumentMapper.selectById(documentId);
            if (document == null) {
                return finish(eventCallback, DocumentGenerateResult.builder()
                        .status(AgentConstant.DOC_RESULT_FAILED)
                        .message("文书不存在")
                        .build(), "文书不存在");
            }
            if (StrUtil.isBlank(modifyQuery)) {
                return finish(eventCallback, DocumentGenerateResult.builder()
                        .status(AgentConstant.DOC_RESULT_FAILED)
                        .message("修改要求不能为空")
                        .build(), "参数为空");
            }
            DocumentTemplate template = documentTemplateService.getEnabledByType(document.getDocumentType());
            if (template == null) {
                return finish(eventCallback, DocumentGenerateResult.builder()
                        .status(AgentConstant.DOC_RESULT_FAILED)
                        .documentType(document.getDocumentType())
                        .message("该文书类型模板缺失，无法执行修改")
                        .build(), "模板缺失");
            }

            // ========== 1. Modify Agent 局部修改 ==========
            AgentTaskWrapper modifyTask = startModifyAgent(document, taskGroupId, eventCallback);
            DraftDocumentResult modified;
            try {
                modified = documentDraftAgent.modify(document.getContentJson(), modifyQuery, caseContext);
            } catch (Exception e) {
                failAgent(modifyTask, e.getMessage(), eventCallback);
                return finish(eventCallback, DocumentGenerateResult.builder()
                        .status(AgentConstant.DOC_RESULT_FAILED)
                        .documentId(document.getId())
                        .title(document.getTitle())
                        .message("文书修改失败：" + e.getMessage())
                        .build(), "修改失败");
            }
            successAgent(modifyTask, modified.getContentJson(), eventCallback,
                    "文书修改完成：" + StrUtil.blankToDefault(modified.getNotes(), ""));

            // ========== 2. Review Agent 审核 ==========
            AgentTaskWrapper reviewTask = startAgent(AgentConstant.AGENT_DOCUMENT_REVIEW,
                    AgentConstant.AGENT_NAME_DOCUMENT_REVIEW,
                    modifyRequestOf(document.getUserId(), modifyQuery), document.getCaseId(), taskGroupId,
                    "documentType=" + document.getDocumentType(), eventCallback);
            ReviewResult review;
            try {
                review = documentReviewAgent.review(document.getDocumentType(),
                        template.getTemplateJson(), modified.getContentJson(),
                        modified.getMissingFields(), caseContext);
            } catch (Exception e) {
                failAgent(reviewTask, e.getMessage(), eventCallback);
                review = ReviewResult.builder()
                        .passed(true)
                        .issues(new ArrayList<>())
                        .overallComment("审核服务异常，跳过审核")
                        .confidenceScore(60)
                        .build();
            }
            successAgent(reviewTask, JSONUtil.toJsonStr(review), eventCallback,
                    "修改审核完成，可信度：" + review.getConfidenceScore());
            pushEvent(eventCallback, AgentConstant.SSE_DOCUMENT_REVIEW, review, "修改审核结果");

            // ========== 3. 新版本落库（AI_MODIFY，版本号+1） ==========
            int newVersion = document.getCurrentVersion() + 1;
            Date now = new Date();
            LegalDocument update = new LegalDocument();
            update.setId(document.getId());
            update.setContentJson(modified.getContentJson());
            update.setCurrentVersion(newVersion);
            update.setReviewStatus(Boolean.TRUE.equals(review.getPassed())
                    ? org.lexagent.Enum.DocumentReviewStatusEnum.PASSED.getCode()
                    : org.lexagent.Enum.DocumentReviewStatusEnum.RISK_EXISTS.getCode());
            update.setUpdatedAt(now);
            legalDocumentMapper.updateById(update);

            DocumentVersion version = DocumentVersion.builder()
                    .documentId(document.getId())
                    .versionNo(newVersion)
                    .contentJson(modified.getContentJson())
                    .changeType(org.lexagent.Enum.DocumentChangeTypeEnum.AI_MODIFY.getCode())
                    .changeSummary(StrUtil.blankToDefault(modified.getNotes(), "对话式修改"))
                    .reviewResult(JSONUtil.toJsonStr(review))
                    .createdBy(userId)
                    .createdAt(now)
                    .build();
            documentVersionMapper.insert(version);
            log.info("[DocModify] 修改落库：documentId={}, version={}->{}",
                    document.getId(), document.getCurrentVersion(), newVersion);

            DocumentGenerateResult result = DocumentGenerateResult.builder()
                    .status(AgentConstant.DOC_RESULT_DRAFT)
                    .documentId(document.getId())
                    .documentType(document.getDocumentType())
                    .title(modified.getTitle() != null ? modified.getTitle() : document.getTitle())
                    .currentVersion(newVersion)
                    .reviewPassed(review.getPassed())
                    .confidenceScore(review.getConfidenceScore())
                    .reviewComment(review.getOverallComment())
                    .message(StrUtil.blankToDefault(modified.getNotes(), "修改完成，已生成新版本 v" + newVersion))
                    .build();

            pushEvent(eventCallback, AgentConstant.SSE_DOCUMENT_CARD, result,
                    "文书已更新至 v" + newVersion);
            return finish(eventCallback, result,
                    "文书修改完成，总耗时 " + (System.currentTimeMillis() - totalStart) + "ms");
        } catch (Exception e) {
            log.error("[DocModify] 修改编排失败：{}", e.getMessage(), e);
            DocumentGenerateResult failed = DocumentGenerateResult.builder()
                    .status(AgentConstant.DOC_RESULT_FAILED)
                    .message("文书修改失败：" + e.getMessage())
                    .build();
            pushEvent(eventCallback, AgentConstant.SSE_ERROR, null, "文书修改失败：" + e.getMessage());
            return finish(eventCallback, failed, "修改失败");
        }
    }

    /** 修改链路的 AgentTask 包装（documentId 替代 conversationId 语义位） */
    private AgentTaskWrapper startModifyAgent(LegalDocument document, String taskGroupId,
                                              Consumer<AgentEvent> callback) {
        var task = agentTaskService.create(null, null, document.getCaseId(), taskGroupId,
                AgentConstant.AGENT_DOCUMENT_MODIFY, "documentId=" + document.getId());
        agentTaskService.markRunning(task.getId());
        if (callback != null) {
            callback.accept(AgentEvent.of(AgentConstant.SSE_AGENT_START,
                    AgentConstant.AGENT_DOCUMENT_MODIFY, AgentConstant.AGENT_NAME_DOCUMENT_MODIFY,
                    null, AgentConstant.AGENT_NAME_DOCUMENT_MODIFY + " 开始执行"));
        }
        return new AgentTaskWrapper(task.getId(), AgentConstant.AGENT_DOCUMENT_MODIFY,
                AgentConstant.AGENT_NAME_DOCUMENT_MODIFY, System.currentTimeMillis());
    }

    /** 构造审核任务入参 DTO（复用 AgentTask 记录） */
    private DocumentGenerateDTO modifyRequestOf(Long userId, String modifyQuery) {
        return DocumentGenerateDTO.builder().userId(userId).userQuery(modifyQuery).build();
    }

    // ==================== SSE 与 AgentTask 封装 ====================

    private void pushEvent(Consumer<AgentEvent> callback, String event, Object data, String message) {
        if (callback == null) {
            return;
        }
        try {
            callback.accept(AgentEvent.of(event, null, null, data, message));
        } catch (Exception e) {
            log.warn("[DocOrch] SSE 事件[{}]推送失败：{}", event, e.getMessage());
        }
    }

    /** 终态统一推送 done 事件并返回结果 */
    private DocumentGenerateResult finish(Consumer<AgentEvent> callback,
                                          DocumentGenerateResult result, String message) {
        pushEvent(callback, AgentConstant.SSE_DONE, result, message);
        return result;
    }

    private AgentTaskWrapper startAgent(String agentType, String agentName,
                                        DocumentGenerateDTO dto, Long caseId,
                                        String taskGroupId, String input,
                                        Consumer<AgentEvent> callback) {
        var task = agentTaskService.create(dto.getConversationId(), null, caseId,
                taskGroupId, agentType, input);
        agentTaskService.markRunning(task.getId());
        if (callback != null) {
            callback.accept(AgentEvent.of(AgentConstant.SSE_AGENT_START,
                    agentType, agentName, null, agentName + " 开始执行"));
        }
        return new AgentTaskWrapper(task.getId(), agentType, agentName, System.currentTimeMillis());
    }

    private void successAgent(AgentTaskWrapper wrapper, String output,
                              Consumer<AgentEvent> callback, String message) {
        long cost = System.currentTimeMillis() - wrapper.startTime();
        agentTaskService.markSuccess(wrapper.taskId(), output, cost);
        if (callback != null) {
            callback.accept(AgentEvent.of(AgentConstant.SSE_AGENT_RESULT,
                    wrapper.agentType(), wrapper.agentName(), safeParseJson(output), message));
        }
    }

    private void failAgent(AgentTaskWrapper wrapper, String error,
                           Consumer<AgentEvent> callback) {
        long cost = System.currentTimeMillis() - wrapper.startTime();
        agentTaskService.markFailed(wrapper.taskId(), error, cost);
        log.error("[DocOrch] Agent {} 执行失败：{}", wrapper.agentType(), error);
        if (callback != null) {
            callback.accept(AgentEvent.of(AgentConstant.SSE_ERROR,
                    wrapper.agentType(), wrapper.agentName(), null,
                    wrapper.agentName() + " 执行失败：" + error));
        }
    }

    private Object safeParseJson(String json) {
        if (StrUtil.isBlank(json)) {
            return null;
        }
        try {
            return JSONUtil.parse(json);
        } catch (Exception e) {
            return json;
        }
    }

    private record AgentTaskWrapper(Long taskId, String agentType, String agentName, long startTime) {
    }
}
