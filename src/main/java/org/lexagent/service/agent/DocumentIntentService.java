package org.lexagent.service.agent;

import org.lexagent.model.vo.DocumentIntentResult;

/**
 * 文书意图识别服务（V3.0）
 * <p>
 * 两级识别：规则关键词初筛（零延迟、稳定可复现）→ 未命中时 LLM 意图分类兜底。
 * 普通法律咨询必须返回 matched=false，防止误触发文书流程（验收 21.4.8）。
 */
public interface DocumentIntentService {

    /**
     * 识别用户输入是否为法律文书生成意图
     *
     * @param userQuery 用户本次输入（含补充说明）
     * @return 识别结果（永不返回 null）
     */
    DocumentIntentResult recognize(String userQuery);
}
