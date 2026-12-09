package org.lexagent.service.agent;

import org.lexagent.model.vo.CaseContextVO;
import org.lexagent.model.vo.DraftDocumentResult;

/**
 * Document Draft Agent 服务（V3.0）
 * <p>
 * 案件上下文驱动的法律文书起草：
 * 模板章节结构 + 字段清单 + 案件上下文 → Tiptap JSON 文书内容。
 * 核心约束：缺失信息以【待补充】占位符标注，禁止编造身份证号、金额、日期、地址等。
 */
public interface DocumentDraftAgentService {

    /**
     * 起草法律文书
     *
     * @param documentType     文书类型编码
     * @param templateJson     模板章节结构 JSON
     * @param fieldSchema      字段清单与必填级别 JSON
     * @param userQuery        用户本次要求
     * @param caseContext      案件上下文（可空）
     * @param supplementaryInfo 用户补充信息（追问后的下一轮，可空）
     * @param skipMissing      是否跳过缺失信息追问（true 时全部用占位符）
     * @return 草稿结果（永不返回 null）
     */
    DraftDocumentResult draft(String documentType, String templateJson, String fieldSchema,
                              String userQuery, CaseContextVO caseContext,
                              String supplementaryInfo, boolean skipMissing);

    /**
     * 对话式局部修改（V3.0 阶段六）
     * 未提及章节逐字保留；新信息防幻觉清洗与生成链路同源
     *
     * @param currentContentJson 当前文书内容（Tiptap JSON 字符串）
     * @param modifyQuery        用户自然语言修改要求
     * @param caseContext        案件上下文（可空，新信息唯一来源）
     * @return 修改结果（title 沿用原标题，missingFields 为修改后仍存在的占位相关字段，notes 为修改摘要）
     */
    DraftDocumentResult modify(String currentContentJson, String modifyQuery, CaseContextVO caseContext);

    /**
     * 按模板生成纯占位符骨架内容（无 LLM 依赖）：
     * 供模板样例导出（预览文书效果）复用，只含标题/章节标题/【待补充】占位
     *
     * @param templateJson 模板章节结构 JSON
     * @param fieldSchema  字段清单 JSON
     * @return Tiptap JSON 字符串
     */
    String buildSkeletonJson(String templateJson, String fieldSchema);
}
