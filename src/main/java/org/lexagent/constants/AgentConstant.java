package org.lexagent.constants;

/**
 * Multi-Agent 多智能体协作相关常量
 */
public class AgentConstant {

    // ============ Agent 类型 ============
    public static final String AGENT_CASE_ANALYSIS = "CASE_ANALYSIS";
    public static final String AGENT_LEGAL_SEARCH = "LEGAL_SEARCH";
    public static final String AGENT_LEGAL_ANALYSIS = "LEGAL_ANALYSIS";
    public static final String AGENT_REVIEWER = "REVIEWER";
    public static final String AGENT_EVIDENCE_ANALYSIS = "EVIDENCE_ANALYSIS"; // V2.0 阶段五

    // ============ Agent 中文名 ============
    public static final String AGENT_NAME_CASE_ANALYSIS = "案件事实分析 Agent";
    public static final String AGENT_NAME_LEGAL_SEARCH = "法律检索 Agent";
    public static final String AGENT_NAME_LEGAL_ANALYSIS = "法律分析 Agent";
    public static final String AGENT_NAME_REVIEWER = "法律核验 Agent";
    public static final String AGENT_NAME_EVIDENCE_ANALYSIS = "证据分析 Agent"; // V2.0 阶段五

    // ============ Agent 任务状态 ============
    public static final String TASK_PENDING = "PENDING";
    public static final String TASK_RUNNING = "RUNNING";
    public static final String TASK_SUCCESS = "SUCCESS";
    public static final String TASK_FAILED = "FAILED";

    // ============ 消息角色 ============
    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";

    // ============ 会话状态 ============
    public static final String CONVERSATION_ACTIVE = "ACTIVE";
    public static final String CONVERSATION_ARCHIVED = "ARCHIVED";

    // ============ SSE 事件类型 ============
    public static final String SSE_AGENT_START = "agent_start";
    public static final String SSE_AGENT_RESULT = "agent_result";
    public static final String SSE_CITATION = "citation";
    /** V2.0：字段级流式回答——Agent 完成后立即推送 FinalLegalAnswer 中已就绪的字段（前端渐进渲染+打字机） */
    public static final String SSE_ANSWER_PARTIAL = "answer_partial";
    public static final String SSE_CONTENT = "content";
    public static final String SSE_DONE = "done";
    public static final String SSE_ERROR = "error";

    // ============ Agent 类型（V3.0 文书链路） ============
    public static final String AGENT_DOCUMENT_INTENT = "DOCUMENT_INTENT";       // V3.0 文书意图识别
    public static final String AGENT_DOCUMENT_DRAFT = "DOCUMENT_DRAFT";         // V3.0 文书生成
    public static final String AGENT_DOCUMENT_REVIEW = "DOCUMENT_REVIEW";       // V3.0 文书审核
    public static final String AGENT_DOCUMENT_MODIFY = "DOCUMENT_MODIFY";       // V3.0 文书对话式修改

    public static final String AGENT_NAME_DOCUMENT_INTENT = "文书意图识别 Agent";
    public static final String AGENT_NAME_DOCUMENT_DRAFT = "文书生成 Agent";
    public static final String AGENT_NAME_DOCUMENT_REVIEW = "文书审核 Agent";
    public static final String AGENT_NAME_DOCUMENT_MODIFY = "文书修改 Agent";

    // ============ SSE 事件类型（V3.0 文书链路） ============
    /** 文书意图识别结果推送 */
    public static final String SSE_DOCUMENT_INTENT = "document_intent";
    /** 待补充字段追问推送（不创建文书，等待用户补充） */
    public static final String SSE_DOCUMENT_MISSING = "document_missing";
    /** 文书审核结果推送 */
    public static final String SSE_DOCUMENT_REVIEW = "document_review";
    /** 文书卡片推送（文书已落库，前端展示卡片可打开编辑器） */
    public static final String SSE_DOCUMENT_CARD = "document_card";

    // ============ 文书生成结果状态 ============
    /** 未识别到文书意图（普通咨询） */
    public static final String DOC_RESULT_NOT_DOCUMENT = "NOT_DOCUMENT";
    /** 识别到文书意图但存在必填缺失，等待用户补充 */
    public static final String DOC_RESULT_NEEDS_INFO = "NEEDS_INFO";
    /** 文书已生成并落库 */
    public static final String DOC_RESULT_DRAFT = "DRAFT";
    /** 文书生成失败 */
    public static final String DOC_RESULT_FAILED = "FAILED";

    // ============ 错误消息 ============
    public static final String LLM_CALL_FAILED = "LLM 调用失败，请检查 DeepSeek API Key 配置";
    public static final String AGENT_EXECUTION_FAILED = "Agent 执行失败";
    public static final String CONVERSATION_NOT_EXIST = "会话不存在";
    public static final String MESSAGE_CONTENT_EMPTY = "消息内容不能为空";

    // ============ 最终回答模板 ============
    public static final String RISK_DISCLAIMER = "以上内容用于法律知识科普，不能替代专业法律意见。";

    private AgentConstant() {
    }
}
