package org.lexagent.service;

import org.lexagent.model.entity.DocumentType;
import org.lexagent.model.vo.DocumentTypeInfoVO;

import java.util.List;

/**
 * 文书类型字典服务（V3.0 管理员自定义模板支持）
 * 意图识别规则关键词与 LLM 提示词类型清单均从本表动态加载；
 * 类型中文名解析：字典优先，DocumentTypeEnum 兜底（内置类型）
 */
public interface DocumentTypeService {

    /**
     * 启用中的类型列表（按 sort 升序）
     */
    List<DocumentType> listEnabled();

    /**
     * 启用中的类型概要（typeCode/typeName/intentKeywords），供前端关键词路由
     */
    List<DocumentTypeInfoVO> listEnabledSummaries();

    /**
     * 全部类型列表（含停用，管理端用）
     */
    List<DocumentType> listAll();

    /**
     * 按编码取类型（不校验启用状态）
     */
    DocumentType getByCode(String typeCode);

    /**
     * 类型是否可用（存在且启用）——意图识别校验用
     */
    boolean isTypeEnabled(String typeCode);

    /**
     * 类型中文名解析：字典优先，DocumentTypeEnum 兜底，找不到返回编码本身
     */
    String resolveTypeName(String typeCode);
}
