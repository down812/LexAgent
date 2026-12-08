package org.lexagent.service;

/**
 * LLM 调用封装服务
 * <p>
 * 基于 Spring AI ChatModel 调用 DeepSeek（兼容 OpenAI 协议）。
 * 统一封装：系统提示词 + 用户内容 → 文本结果。
 * 提供 JSON 提取辅助方法，便于各 Agent 解析结构化输出。
 */
public interface LlmService {

    /**
     * 调用 LLM（无系统提示词）
     *
     * @param userMessage 用户消息
     * @return LLM 回复文本
     */
    String chat(String userMessage);

    /**
     * 调用 LLM（带系统提示词）
     *
     * @param systemPrompt 系统提示词
     * @param userMessage   用户消息
     * @return LLM 回复文本
     */
    String chat(String systemPrompt, String userMessage);

    /**
     * 从 LLM 回复中提取 JSON 字符串
     * <p>
     * 处理 LLM 可能包裹的 markdown 代码块（```json ... ```），
     * 以及前后多余的解释性文字。
     *
     * @param raw LLM 原始回复
     * @return 提取出的 JSON 字符串
     */
    String extractJson(String raw);

    /**
     * 检查 LLM 是否可用
     *
     * @return true 表示 ChatModel 已注入可用
     */
    boolean isAvailable();

    /**
     * V2.0 多模态调用：文本 + 图片附件（Spring AI Media）
     * <p>
     * 问诊附件中的图片以多模态方式传给 LLM，使模型能直接"看懂"图片内容。
     * 底层模型不支持多模态时抛出异常，由调用方降级为纯文本（OCR 提取）链路。
     *
     * @param systemPrompt 系统提示词
     * @param userMessage  用户消息（文本）
     * @param media        图片附件列表（Spring AI Media）
     * @return LLM 回复文本
     */
    String chatWithMedia(String systemPrompt, String userMessage, java.util.List<org.springframework.ai.content.Media> media);
}
