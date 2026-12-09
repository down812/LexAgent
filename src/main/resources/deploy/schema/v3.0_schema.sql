-- ============================================
-- LexAgent V3.0 增量数据库迁移脚本
-- 新增：法律文书主表 / 文书版本表 / 文书模板表 / 文书导出记录表
-- 说明：仅在 V2.0 基础上增量建表，不修改已有表结构
-- 执行前提：已执行 schema.sql 与 v2.0_schema.sql（lex_agent 库已存在）
-- ============================================

USE `lex_agent`;

-- ============================================
-- V3.0-1. 法律文书主表 (legal_documents)
-- content_json 保存当前工作内容（Tiptap JSON 结构化数据）
-- review_status 与 status 分开维护：审核结果独立于用户确认状态
-- case_id 允许为空，支持未建立案件的用户生成独立文书
-- ============================================
CREATE TABLE IF NOT EXISTS `legal_documents` (
    `id`              bigint        NOT NULL AUTO_INCREMENT COMMENT '文书ID',
    `user_id`         bigint        NOT NULL COMMENT '所属用户ID',
    `case_id`         bigint                 DEFAULT NULL COMMENT '关联案件ID(可为空)',
    `conversation_id` bigint                 DEFAULT NULL COMMENT '来源会话ID(可为空)',
    `title`           varchar(255)  NOT NULL COMMENT '文书名称',
    `document_type`   varchar(100)  NOT NULL COMMENT '文书类型编码(LABOR_ARBITRATION_APPLICATION劳动仲裁申请书/CIVIL_COMPLAINT民事起诉状/CIVIL_DEFENSE民事答辩状)',
    `status`          varchar(30)   NOT NULL DEFAULT 'GENERATING' COMMENT '文书状态(GENERATING生成中/NEEDS_INFO待补充/REVIEWING待审核/DRAFT草稿/CONFIRMED已确认/ARCHIVED已归档/FAILED生成失败)',
    `review_status`   varchar(30)            DEFAULT 'PENDING' COMMENT '审核状态(PENDING待审核/PASSED通过/RISK_EXISTS存在风险/FAILED审核失败)',
    `current_version` int           NOT NULL DEFAULT 1 COMMENT '当前版本号',
    `content_json`    json                   DEFAULT NULL COMMENT '当前文书结构(Tiptap JSON)',
    `missing_fields`  json                   DEFAULT NULL COMMENT '待补充字段列表',
    `source_info`     json                   DEFAULT NULL COMMENT '事实与法律依据来源信息',
    `created_at`      datetime               DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`      datetime               DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`         tinyint                DEFAULT 0 COMMENT '逻辑删除标记(0否/1是)',
    PRIMARY KEY (`id`),
    KEY `idx_doc_user_id` (`user_id`),
    KEY `idx_doc_case_id` (`case_id`),
    KEY `idx_doc_status` (`status`),
    KEY `idx_doc_type` (`document_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='法律文书主表';

-- ============================================
-- V3.0-2. 文书版本表 (document_versions)
-- 记录每次 AI 生成 / AI 修改 / 用户保存 / 版本恢复的完整内容
-- 自动保存只更新主表工作草稿，不创建版本记录
-- ============================================
CREATE TABLE IF NOT EXISTS `document_versions` (
    `id`             bigint        NOT NULL AUTO_INCREMENT COMMENT '版本记录ID',
    `document_id`    bigint        NOT NULL COMMENT '文书ID',
    `version_no`     int           NOT NULL COMMENT '版本号',
    `content_json`   json                   DEFAULT NULL COMMENT '该版本完整内容(Tiptap JSON)',
    `change_type`    varchar(30)   NOT NULL COMMENT '修改类型(AI_GENERATE生成/AI_MODIFY修改/USER_EDIT用户编辑/RESTORE版本恢复/USER_CONFIRM用户确认)',
    `change_summary` varchar(500)           DEFAULT NULL COMMENT '修改摘要',
    `review_result`  json                   DEFAULT NULL COMMENT '对应审核结果',
    `created_by`     bigint        NOT NULL COMMENT '操作用户ID',
    `created_at`     datetime               DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_doc_version` (`document_id`, `version_no`),
    KEY `idx_dv_document_id` (`document_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文书版本表';

-- ============================================
-- V3.0-3. 文书模板表 (document_templates)
-- 模板结构与字段校验规则由服务端控制，不由模型临时生成
-- ============================================
CREATE TABLE IF NOT EXISTS `document_templates` (
    `id`               bigint        NOT NULL AUTO_INCREMENT COMMENT '模板ID',
    `document_type`    varchar(100)  NOT NULL COMMENT '文书类型编码',
    `template_name`    varchar(255)  NOT NULL COMMENT '模板名称',
    `template_json`    json                   DEFAULT NULL COMMENT '模板章节结构定义',
    `field_schema`     json                   DEFAULT NULL COMMENT '字段定义与校验规则(必填级别REQUIRED必须补充/RECOMMENDED建议补充/OPTIONAL可选)',
    `template_version` int           NOT NULL DEFAULT 1 COMMENT '模板版本',
    `enabled`          tinyint                DEFAULT 1 COMMENT '是否启用(0停用/1启用)',
    `created_at`       datetime               DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`       datetime               DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_template_type_version` (`document_type`, `template_version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文书模板表';

-- ============================================
-- V3.0-4. 文书导出记录表 (document_exports)
-- 追踪 DOCX/PDF 文件生成情况，下载经权限控制的接口完成
-- ============================================
CREATE TABLE IF NOT EXISTS `document_exports` (
    `id`            bigint         NOT NULL AUTO_INCREMENT COMMENT '导出记录ID',
    `document_id`   bigint         NOT NULL COMMENT '文书ID',
    `version_no`    int            NOT NULL COMMENT '导出的版本号',
    `export_type`   varchar(20)    NOT NULL COMMENT '导出类型(DOCX/PDF)',
    `file_name`     varchar(255)            DEFAULT NULL COMMENT '文件名称',
    `file_path`     varchar(1000)           DEFAULT NULL COMMENT '服务端文件存储路径(不暴露给前端)',
    `file_size`     bigint                  DEFAULT NULL COMMENT '文件大小(字节)',
    `export_status` varchar(30)    NOT NULL DEFAULT 'SUCCESS' COMMENT '导出状态(SUCCESS成功/FAILED失败)',
    `error_msg`     varchar(500)            DEFAULT NULL COMMENT '失败原因',
    `created_at`    datetime                DEFAULT CURRENT_TIMESTAMP COMMENT '导出时间',
    PRIMARY KEY (`id`),
    KEY `idx_export_document_id` (`document_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文书导出记录表';

-- ============================================
-- V3.0-5. 模板种子数据：劳动仲裁申请书（P0 首期模板）
-- template_json：章节结构骨架
-- field_schema：信息完整性检查所需字段定义
-- ============================================
INSERT INTO `document_templates`
    (`document_type`, `template_name`, `template_json`, `field_schema`, `template_version`, `enabled`)
SELECT * FROM (
    SELECT
        'LABOR_ARBITRATION_APPLICATION' AS document_type,
        '劳动人事争议仲裁申请书模板' AS template_name,
        '{
  "title": "劳动人事争议仲裁申请书",
  "sections": [
    { "type": "APPLICANT_INFO",    "title": "申请人信息",     "contentType": "FIELDS", "fields": ["name", "gender", "idNumber", "address", "phone"] },
    { "type": "RESPONDENT_INFO",   "title": "被申请人信息",   "contentType": "FIELDS", "fields": ["name", "address", "legalRepresentative", "phone"] },
    { "type": "ARBITRATION_CLAIMS","title": "仲裁请求",       "contentType": "LIST" },
    { "type": "FACTS_AND_REASONS", "title": "事实与理由",     "contentType": "PARAGRAPH" },
    { "type": "EVIDENCE_LIST",     "title": "证据和证据来源", "contentType": "LIST" },
    { "type": "CLOSING",           "title": "结尾",           "contentType": "PARAGRAPH" }
  ]
}' AS template_json,
        '{
  "fields": [
    { "key": "applicant.name",                  "label": "申请人姓名",           "requiredLevel": "REQUIRED",    "section": "APPLICANT_INFO" },
    { "key": "applicant.idNumber",              "label": "申请人身份证号码",     "requiredLevel": "RECOMMENDED", "section": "APPLICANT_INFO" },
    { "key": "applicant.address",               "label": "申请人住所地",         "requiredLevel": "RECOMMENDED", "section": "APPLICANT_INFO" },
    { "key": "applicant.phone",                 "label": "申请人联系方式",       "requiredLevel": "RECOMMENDED", "section": "APPLICANT_INFO" },
    { "key": "respondent.name",                 "label": "被申请人名称(用人单位)","requiredLevel": "REQUIRED",    "section": "RESPONDENT_INFO" },
    { "key": "respondent.address",              "label": "被申请人住所地/注册地址","requiredLevel": "RECOMMENDED","section": "RESPONDENT_INFO" },
    { "key": "respondent.legalRepresentative",  "label": "法定代表人/主要负责人", "requiredLevel": "OPTIONAL",    "section": "RESPONDENT_INFO" },
    { "key": "laborRelation.startDate",         "label": "劳动关系建立时间",     "requiredLevel": "RECOMMENDED", "source": "caseFact" },
    { "key": "laborRelation.contractSigned",    "label": "劳动合同签订情况",     "requiredLevel": "RECOMMENDED", "source": "caseFact" },
    { "key": "laborRelation.disputeProcess",    "label": "劳动争议发生经过",     "requiredLevel": "REQUIRED",    "source": "caseFact" },
    { "key": "claims.items",                    "label": "具体仲裁请求及金额",   "requiredLevel": "REQUIRED",    "source": "caseFact+userInput" },
    { "key": "claims.amountBasis",              "label": "请求金额计算依据",     "requiredLevel": "RECOMMENDED", "source": "caseFact" },
    { "key": "evidence.items",                  "label": "相关证据材料",         "requiredLevel": "RECOMMENDED", "source": "caseEvidence" }
  ],
  "rules": {
    "missingFieldPolicy": "REQUIRED缺失时向用户追问；用户选择跳过则使用【待补充】占位符标记，不得编造",
    "placeholder": "【待补充：{fieldLabel}】"
  }
}' AS field_schema,
        1 AS template_version,
        1 AS enabled
) AS seed
WHERE NOT EXISTS (
    SELECT 1 FROM `document_templates`
    WHERE `document_type` = 'LABOR_ARBITRATION_APPLICATION'
);
