package org.lexagent.service.agent;

import org.lexagent.model.vo.CaseContextVO;
import org.lexagent.model.vo.ReviewResult;

import java.util.List;

/**
 * Document Review Agent 服务（V3.0）
 * <p>
 * 文书双重审核（与法律咨询 Reviewer 同思路）：
 * 1. 算法预检（不依赖 LLM）：章节结构完整性、编造值检测、占位符规范性、风险表述
 * 2. LLM 深度审核：事实一致性、法律依据真实性、表达规范性
 */
public interface DocumentReviewAgentService {

    /**
     * 审核文书草稿
     *
     * @param documentType  文书类型编码
     * @param templateJson  模板章节结构 JSON
     * @param contentJson   文书内容 Tiptap JSON 字符串
     * @param missingFields 起草时声明的缺失字段 key 列表（可空）
     * @param caseContext   案件上下文（可空）
     * @return 审核结果（永不返回 null）
     */
    ReviewResult review(String documentType, String templateJson, String contentJson,
                        List<String> missingFields, CaseContextVO caseContext);
}
