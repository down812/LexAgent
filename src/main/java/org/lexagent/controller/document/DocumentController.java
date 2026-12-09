package org.lexagent.controller.document;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.lexagent.constants.AgentConstant;
import org.lexagent.context.LoginContext;
import org.lexagent.exception.BusinessException;
import org.lexagent.model.dto.DocumentGenerateDTO;
import org.lexagent.model.dto.DocumentQueryDTO;
import org.lexagent.model.dto.DocumentSaveDTO;
import org.lexagent.model.entity.Conversation;
import org.lexagent.model.entity.DocumentExport;
import org.lexagent.model.vo.AgentEvent;
import org.lexagent.model.vo.DocumentExportVO;
import org.lexagent.model.vo.DocumentGenerateResult;
import org.lexagent.model.vo.DocumentTemplateVO;
import org.lexagent.model.vo.DocumentVO;
import org.lexagent.result.PageResult;
import org.lexagent.result.Result;
import org.lexagent.service.CaseContextService;
import org.lexagent.service.CaseService;
import org.lexagent.service.ConversationService;
import org.lexagent.service.DocumentExportService;
import org.lexagent.service.DocumentService;
import org.lexagent.service.DocumentTemplateService;
import org.lexagent.service.DocumentTypeService;
import org.lexagent.service.MessageService;
import org.lexagent.service.agent.DocumentOrchestratorService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 法律文书控制器（V3.0）
 * <p>
 * 文书生成走 SSE 流式（事件序列：agent_start → agent_result → document_intent /
 * document_missing / document_review / document_card → done），
 * 生成结果同时以 assistant 消息落库，保证刷新后聊天区的文书卡片可恢复。
 * 其余为常规 REST：分页 / 详情 / 保存 / 确认 / 归档 / 模板列表。
 */
@Tag(name = "法律文书")
@RestController
@Slf4j
@RequestMapping("/document")
public class DocumentController {

    @Autowired
    private DocumentOrchestratorService documentOrchestratorService;

    @Autowired
    private DocumentService documentService;

    @Autowired
    private DocumentTypeService documentTypeService;

    @Autowired
    private DocumentTemplateService documentTemplateService;

    @Autowired
    private DocumentExportService documentExportService;

    @Autowired
    private ConversationService conversationService;

    @Autowired
    private MessageService messageService;

    @Autowired
    private CaseContextService caseContextService;

    @Autowired
    private CaseService caseService;

    @Autowired
    private AsyncTaskExecutor asyncTaskExecutor;

    @Value("${lexagent.rag.agent.timeout-ms:120000}")
    private long agentTimeoutMs;

    // ==================== 文书生成（SSE） ====================

    /**
     * 对话式文书生成（SSE 流式）
     * <p>
     * 前端使用 fetch() 消费 text/event-stream，响应头需携带 token。
     * 可能的结果（done 事件 data）：
     * - NOT_DOCUMENT：普通咨询（前端可提示走咨询流程）
     * - NEEDS_INFO：必填信息缺失，data.missingFields 为追问清单
     * - DRAFT：文书已生成，data.documentId 可打开编辑器
     * - FAILED：生成失败
     */
    @PostMapping(value = "/generate", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "对话式法律文书生成（SSE流式输出）",
            description = "识别文书意图，汇聚案件上下文，由 Document Draft Agent 生成文书并经 Document Review 审核，SSE 实时推送全过程")
    public SseEmitter generate(
            @RequestParam("conversationId") String conversationId,
            @RequestParam("query") String query,
            @RequestParam(value = "caseId", required = false) Long caseId,
            @RequestParam(value = "supplementaryInfo", required = false) String supplementaryInfo,
            @RequestParam(value = "skipMissing", required = false, defaultValue = "false") Boolean skipMissing) {
        // 1. 同步获取登录用户（异步线程无 ThreadLocal）
        Long userId = LoginContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (StrUtil.isBlank(query)) {
            throw new BusinessException("请求内容不能为空");
        }

        // 2. 案件上下文：权限校验 + 组装必须在主线程完成
        org.lexagent.model.vo.CaseContextVO loadedContext = null;
        if (caseId != null) {
            loadedContext = caseContextService.load(caseId);
        }
        final org.lexagent.model.vo.CaseContextVO caseContext = loadedContext;

        log.info("文书生成请求：userId={}, conversationId={}, query长度={}, caseId={}, skipMissing={}",
                userId, conversationId, StrUtil.length(query), caseId, skipMissing);

        // 3. 会话处理与消息落库（卡片随会话持久化，刷新后可恢复）
        Conversation conversation = conversationService.getOrCreate(userId, conversationId, query);
        final Long convId = conversation.getId();
        if (caseContext != null) {
            caseService.linkConversationIfAbsent(caseContext.getCaseId(), convId);
        }
        messageService.save(convId, "user", query);

        // 4. SSE 通道
        SseEmitter emitter = new SseEmitter(agentTimeoutMs + 30000);

        // 5. 异步编排：过滤编排器内部的 done 事件，消息落库后由控制器统一推送 done
        final DocumentGenerateDTO dto = DocumentGenerateDTO.builder()
                .userId(userId)
                .userQuery(query)
                .conversationId(convId)
                .caseId(caseId)
                .supplementaryInfo(supplementaryInfo)
                .skipMissing(skipMissing)
                .build();
        asyncTaskExecutor.execute(() -> {
            try {
                DocumentGenerateResult result = documentOrchestratorService.generate(dto,
                        caseContext, event -> {
                            if (!AgentConstant.SSE_DONE.equals(event.getEvent())) {
                                sendSseEvent(emitter, event);
                            }
                        });

                // 生成结果以 assistant 消息落库（文书卡片/追问清单随会话持久化）
                String resultJson = JSONUtil.toJsonStr(result);
                org.lexagent.model.entity.Message answerMessage =
                        messageService.save(convId, "assistant", resultJson);

                sendSseEvent(emitter, AgentEvent.of(AgentConstant.SSE_DONE, null, null,
                        Map.of("assistantMessageId", answerMessage.getId(),
                                "status", StrUtil.blankToDefault(result.getStatus(), ""),
                                "documentId", result.getDocumentId() == null ? -1 : result.getDocumentId()),
                        "文书流程结束"));
            } catch (Exception e) {
                log.error("文书编排失败：{}", e.getMessage(), e);
                sendSseEvent(emitter, AgentEvent.of(AgentConstant.SSE_ERROR, null, null,
                        null, "处理失败：" + e.getMessage()));
            } finally {
                emitter.complete();
            }
        });

        emitter.onTimeout(() -> {
            log.warn("文书生成 SSE 连接超时");
            emitter.complete();
        });
        emitter.onError(e -> {
            log.warn("文书生成 SSE 连接异常：{}", e.getMessage());
            emitter.complete();
        });
        return emitter;
    }

    // ==================== 对话式修改（V3.0 阶段六，SSE） ====================

    /**
     * 对话式修改文书（SSE 流式，仅 DOCUMENT 工作模式调用）
     * 事件序列：agent_start → agent_result → document_review / document_card → done
     * 权限校验在请求线程内完成（documentService.detail），异步线程只做编排
     */
    @PostMapping(value = "/{id}/modify", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "对话式修改文书（SSE流式输出）",
            description = "Modify Agent 局部修改 → Review 审核 → 新版本（AI_MODIFY）落库")
    public SseEmitter modify(
            @PathVariable Long id,
            @RequestParam("query") String query,
            @RequestParam(value = "conversationId", required = false) String conversationId,
            @RequestParam(value = "caseId", required = false) Long caseId) {
        Long userId = LoginContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (StrUtil.isBlank(query)) {
            throw new BusinessException("修改要求不能为空");
        }
        // 请求线程内完成属主校验（detail 内含 checkPermission）
        org.lexagent.model.vo.DocumentVO doc = documentService.detail(id);

        // 案件上下文：显式 caseId 优先，否则用文书关联案件（均在请求线程加载，规避 ThreadLocal）
        Long ctxCaseId = caseId != null ? caseId : doc.getCaseId();
        org.lexagent.model.vo.CaseContextVO loaded = null;
        if (ctxCaseId != null) {
            try {
                loaded = caseContextService.load(ctxCaseId);
            } catch (Exception e) {
                // 案件上下文加载失败不阻断修改（修改可不依赖案件事实）
                log.warn("修改文书[{}]案件上下文加载失败，跳过注入：{}", id, e.getMessage());
            }
        }
        final org.lexagent.model.vo.CaseContextVO caseContext = loaded;

        // 会话与消息持久化（可空：版本面板内触发时可无会话）
        final Long convId;
        if (StrUtil.isNotBlank(conversationId)) {
            Conversation conversation = conversationService.getOrCreate(userId, conversationId, query);
            convId = conversation.getId();
            messageService.save(convId, "user", query);
        } else {
            convId = null;
        }

        log.info("文书修改请求：userId={}, documentId={}, query长度={}", userId, id, StrUtil.length(query));
        SseEmitter emitter = new SseEmitter(agentTimeoutMs + 30000);
        asyncTaskExecutor.execute(() -> {
            try {
                DocumentGenerateResult result = documentOrchestratorService.modify(
                        id, userId, query, caseContext, event -> {
                            if (!AgentConstant.SSE_DONE.equals(event.getEvent())) {
                                sendSseEvent(emitter, event);
                            }
                        });
                if (convId != null) {
                    // 修改结果随会话持久化（卡片可恢复）
                    messageService.save(convId, "assistant", JSONUtil.toJsonStr(result));
                }
                sendSseEvent(emitter, AgentEvent.of(AgentConstant.SSE_DONE, null, null,
                        result, "修改流程结束"));
            } catch (Exception e) {
                log.error("文书修改编排失败：{}", e.getMessage(), e);
                sendSseEvent(emitter, AgentEvent.of(AgentConstant.SSE_ERROR, null, null,
                        null, "处理失败：" + e.getMessage()));
            } finally {
                emitter.complete();
            }
        });
        emitter.onTimeout(() -> emitter.complete());
        emitter.onError(e -> emitter.complete());
        return emitter;
    }

    // ==================== 版本管理（V3.0 阶段六） ====================

    @GetMapping("/{id}/versions")
    @Operation(summary = "文书版本列表", description = "按版本号倒序，不携带内容")
    public Result<List<org.lexagent.model.vo.DocumentVersionVO>> versions(@PathVariable Long id) {
        return Result.success(documentService.listVersions(id));
    }

    @GetMapping("/{id}/versions/{versionNo}")
    @Operation(summary = "版本详情", description = "含完整 contentJson 与审核结果")
    public Result<org.lexagent.model.vo.DocumentVersionVO> versionDetail(
            @PathVariable Long id, @PathVariable Integer versionNo) {
        return Result.success(documentService.getVersion(id, versionNo));
    }

    @PostMapping("/{id}/versions/{versionNo}/restore")
    @Operation(summary = "恢复至历史版本", description = "以该版本内容创建新版本（RESTORE），历史版本保留可追溯")
    public Result<DocumentVO> restoreVersion(@PathVariable Long id, @PathVariable Integer versionNo) {
        return Result.success(documentService.restoreVersion(id, versionNo));
    }

    private void sendSseEvent(SseEmitter emitter, AgentEvent event) {
        try {
            emitter.send(SseEmitter.event()
                    .name(event.getEvent())
                    .data(event)
                    .id(String.valueOf(event.getTimestamp())));
        } catch (Exception e) {
            log.warn("SSE 发送失败：{}", e.getMessage());
        }
    }

    // ==================== 文书查询与编辑 ====================

    @PostMapping("/page")
    @Operation(summary = "分页查询我的文书")
    public Result<PageResult<DocumentVO>> page(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestBody(required = false) DocumentQueryDTO queryDTO) {
        return Result.success(documentService.page(pageNum, pageSize, queryDTO));
    }

    @GetMapping("/{id}")
    @Operation(summary = "文书详情", description = "返回文书完整内容（Tiptap JSON），供编辑器回显")
    public Result<DocumentVO> detail(@PathVariable Long id) {
        return Result.success(documentService.detail(id));
    }

    @PutMapping("/{id}/content")
    @Operation(summary = "保存文书内容",
            description = "自动保存（createVersion=false）只更新内容；手动保存（createVersion=true）创建版本记录。expectedVersion 用于并发冲突检测")
    public Result<DocumentVO> saveContent(@PathVariable Long id, @RequestBody DocumentSaveDTO dto) {
        return Result.success(documentService.saveContent(id, dto));
    }

    @PutMapping("/{id}/confirm")
    @Operation(summary = "确认文书", description = "status → CONFIRMED，创建 USER_CONFIRM 版本记录")
    public Result<DocumentVO> confirm(@PathVariable Long id) {
        return Result.success(documentService.confirm(id));
    }

    @PutMapping("/{id}/archive")
    @Operation(summary = "归档文书", description = "status → ARCHIVED，归档后不可编辑")
    public Result<String> archive(@PathVariable Long id) {
        documentService.archive(id);
        return Result.success("文书已归档");
    }

    @GetMapping("/templates")
    @Operation(summary = "已启用文书模板列表")
    public Result<List<DocumentTemplateVO>> templates() {
        return Result.success(documentService.listEnabledTemplates());
    }

    @GetMapping("/types")
    @Operation(summary = "已启用文书类型概要（前端意图路由用）",
            description = "返回类型编码/名称/意图识别关键词；前端按关键词预路由到文书生成链路，"
                    + "与后端 DocumentIntentService 规则同源。管理员新增类型后立即生效")
    public Result<List<org.lexagent.model.vo.DocumentTypeInfoVO>> types() {
        return Result.success(documentTypeService.listEnabledSummaries());
    }

    // ==================== 管理端：文书模板管理（V3.0，仅管理员） ====================

    @GetMapping("/template/admin/list")
    @Operation(summary = "管理端模板列表（类型字典+最新模板联查）")
    public Result<List<org.lexagent.model.vo.DocumentTemplateAdminVO>> adminList() {
        checkAdmin();
        return Result.success(documentTemplateService.adminList());
    }

    @PostMapping("/template")
    @Operation(summary = "新增文书类型与模板", description = "类型字典+模板一体保存，保存前做 JSON 结构校验")
    public Result<org.lexagent.model.vo.DocumentTemplateAdminVO> createTemplate(
            @RequestBody org.lexagent.model.dto.DocumentTemplateAdminDTO dto) {
        checkAdmin();
        return Result.success(documentTemplateService.saveTemplate(dto, true));
    }

    @PutMapping("/template")
    @Operation(summary = "更新文书类型与模板", description = "模板版本自动+1，历史版本保留可追溯")
    public Result<org.lexagent.model.vo.DocumentTemplateAdminVO> updateTemplate(
            @RequestBody org.lexagent.model.dto.DocumentTemplateAdminDTO dto) {
        checkAdmin();
        return Result.success(documentTemplateService.saveTemplate(dto, false));
    }

    @PutMapping("/template/{typeCode}/disable")
    @Operation(summary = "停用文书类型及其全部模板",
            description = "已有文书仍可编辑/导出，只是不能再新增生成")
    public Result<String> disableTemplate(@PathVariable String typeCode) {
        checkAdmin();
        documentTemplateService.disableTemplate(typeCode);
        return Result.success("类型已停用");
    }

    @GetMapping("/template/admin/stats")
    @Operation(summary = "模板使用统计", description = "按类型聚合文书总数/近30天/确认占比/审核通过率/最近生成时间")
    public Result<List<org.lexagent.model.vo.DocumentTemplateStatsVO>> usageStats() {
        checkAdmin();
        return Result.success(documentTemplateService.usageStats());
    }

    /**
     * 样例导出：按模板骨架渲染 DOCX/PDF（纯占位符，无编造信息），
     * 直接返回文件字节流（不落导出记录）
     */
    @PostMapping("/template/{typeCode}/sample-export")
    @Operation(summary = "模板样例导出（预览文书效果）",
            description = "exportType=DOCX|PDF；用真实导出渲染器渲染模板骨架，供管理员验证配置效果")
    public ResponseEntity<byte[]> sampleExport(
            @PathVariable String typeCode,
            @RequestParam(defaultValue = "DOCX") String exportType) {
        checkAdmin();
        org.lexagent.model.vo.DocumentSampleExportVO sample =
                documentTemplateService.exportSample(typeCode, exportType);
        String encodedName = java.net.URLEncoder.encode(
                StrUtil.blankToDefault(sample.getFileName(), "sample"), StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .contentType("pdf".equalsIgnoreCase(
                        sample.getFileName().substring(sample.getFileName().lastIndexOf('.') + 1))
                        ? MediaType.APPLICATION_PDF
                        : MediaType.parseMediaType(
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .header("Content-Disposition", "attachment; filename*=UTF-8''" + encodedName)
                .contentLength(sample.getContent().length)
                .body(sample.getContent());
    }

    /** 管理员权限校验：type 为 0(超管) 或 1(管理员) */
    private void checkAdmin() {
        Integer type = LoginContext.getUserType();
        if (type == null || type > org.lexagent.Enum.UserEnum.ADMIN.getCode()) {
            throw new org.lexagent.exception.PermissionDeniedException(
                    org.lexagent.constants.MessageConstant.NO_PERMISSION_ADMIN_REQUIRED);
        }
    }

    // ==================== 文书导出（V3.0 阶段五） ====================

    /**
     * 导出文书文件（DOCX/PDF）
     * 返回导出记录（含 placeholderCount，前端据此提示"存在待补充字段"）
     * 下载需再调用 /document/export/{exportId}/download
     */
    @PostMapping("/{id}/export")
    @Operation(summary = "导出文书文件",
            description = "exportType=DOCX 或 PDF；文件服务端存储，返回导出记录ID用于下载")
    public Result<DocumentExportVO> exportDocument(
            @PathVariable Long id,
            @RequestParam(defaultValue = "DOCX") String exportType) {
        return Result.success(documentExportService.export(id, exportType));
    }

    /**
     * 下载导出文件（属主校验，文件路径不暴露）
     * 返回原始字节流（非 Result 包装），文件名 UTF-8 编码支持中文
     */
    @GetMapping("/export/{exportId}/download")
    @Operation(summary = "下载导出文件", description = "经属主权限校验后返回文件字节流")
    public ResponseEntity<byte[]> downloadExport(@PathVariable Long exportId) {
        DocumentExport record = documentExportService.loadForDownload(exportId);
        Path path = Paths.get(record.getFilePath());
        if (!Files.exists(path)) {
            throw new BusinessException("导出文件已失效，请重新导出");
        }
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(path);
        } catch (IOException e) {
            throw new BusinessException("读取导出文件失败：" + e.getMessage());
        }
        String encodedName = java.net.URLEncoder.encode(
                StrUtil.blankToDefault(record.getFileName(), "document"), StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .contentType(record.getExportType().equalsIgnoreCase("PDF")
                        ? MediaType.APPLICATION_PDF
                        : MediaType.parseMediaType(
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .header("Content-Disposition", "attachment; filename*=UTF-8''" + encodedName)
                .contentLength(bytes.length)
                .body(bytes);
    }
}
