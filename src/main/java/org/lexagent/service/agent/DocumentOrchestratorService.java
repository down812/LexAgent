package org.lexagent.service.agent;

import org.lexagent.model.dto.DocumentGenerateDTO;
import org.lexagent.model.vo.CaseContextVO;
import org.lexagent.model.vo.DocumentGenerateResult;

import java.util.function.Consumer;

/**
 * 文书生成编排服务（V3.0）
 * <p>
 * 编排流程：
 * 1. 文书意图识别（规则 + LLM）—— 未命中直接返回普通咨询
 * 2. 加载文书模板（服务端控制）
 * 3. Document Draft Agent 起草（含信息完整性评估）
 * 4. 必填字段缺失时进入 NEEDS_INFO：推送追问清单，不创建文书；用户明确跳过或补充后重试
 * 5. Document Review Agent 审核（算法预检 + LLM）
 * 6. 文书落库（legal_documents + document_versions v1）并推送 document_card 事件
 * <p>
 * caseContext 必须由调用方在请求线程内预先加载（权限校验依赖 ThreadLocal，
 * SSE 异步线程中不可用）。userId 同理由 Controller 从登录态读取后传入 DTO。
 */
public interface DocumentOrchestratorService {

    /**
     * 编排一次文书生成
     *
     * @param dto           生成请求（含 userId）
     * @param caseContext   预加载的案件上下文（可空）
     * @param eventCallback SSE 事件回调（可空，测试时可传 null）
     * @return 编排结果（永不返回 null）
     */
    DocumentGenerateResult generate(DocumentGenerateDTO dto, CaseContextVO caseContext,
                                    Consumer<org.lexagent.model.vo.AgentEvent> eventCallback);

    /**
     * 对话式修改文书（V3.0 阶段六）
     * Modify Agent 局部修改 → Review 审核 → 新版本（AI_MODIFY）落库
     * 权限校验由调用方在请求线程完成（Controller 通过 documentService.detail 校验属主）
     *
     * @param documentId    文书ID（调用方已校验属主）
     * @param userId        操作用户ID（版本记录 created_by）
     * @param modifyQuery   用户自然语言修改要求
     * @param caseContext   预加载的案件上下文（可空）
     * @param eventCallback SSE 事件回调（可空）
     * @return 编排结果（status=DRAFT，携带新版本号）
     */
    DocumentGenerateResult modify(Long documentId, Long userId, String modifyQuery,
                                  org.lexagent.model.vo.CaseContextVO caseContext,
                                  Consumer<org.lexagent.model.vo.AgentEvent> eventCallback);
}
