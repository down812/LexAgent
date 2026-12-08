package org.lexagent.service.agent;

import org.lexagent.model.vo.CaseAnalysisResult;

/**
 * Case Analysis Agent（案件事实分析 Agent）
 * <p>
 * 职责：将用户自然语言描述转换为结构化案件信息。
 * 输入：用户法律问题
 * 输出：domain / caseType / facts / disputePoints / missingInformation
 */
public interface CaseAnalysisAgentService {

    /**
     * 分析用户问题，提取结构化案件信息
     *
     * @param userQuery 用户法律问题描述
     * @return 结构化案件分析结果
     */
    CaseAnalysisResult analyze(String userQuery);

    /**
     * V2.0 阶段五（CHAT-001）：带案件档案上下文的分析
     * 上下文为空时退化为普通分析
     *
     * @param userQuery       用户本次问题
     * @param caseContextText 案件档案上下文文本（可为 null/空）
     */
    default CaseAnalysisResult analyze(String userQuery, String caseContextText) {
        return analyze(userQuery);
    }

    /**
     * V2.0 问诊附件：带图片附件的多模态分析
     * 图片以 Spring AI Media 传给 LLM；多模态调用失败自动降级纯文本链路
     * （附件的 OCR/解析文本已在 caseContextText 中，降级不丢信息）
     *
     * @param userQuery       用户本次问题
     * @param caseContextText 参考上下文（案件档案/对话历史/附件提取文本）
     * @param imageAttachments 图片附件（含原始字节与 MIME 类型），可为 null
     */
    default CaseAnalysisResult analyze(String userQuery, String caseContextText,
                                       java.util.List<org.lexagent.model.vo.ConsultAttachment> imageAttachments) {
        return analyze(userQuery, caseContextText);
    }
}
