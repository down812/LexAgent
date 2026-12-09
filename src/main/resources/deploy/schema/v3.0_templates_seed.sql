-- ============================================
-- LexAgent V3.0 模板种子数据（补充）
-- 新增：民事起诉状 / 民事答辩状（与劳动仲裁申请书同结构）
-- 说明：幂等插入（WHERE NOT EXISTS），可重复执行
-- 执行前提：已执行 v3.0_schema.sql（document_templates 表已存在）
-- ============================================

USE `lex_agent`;

-- ============================================
-- 种子数据 2：民事起诉状（CIVIL_COMPLAINT）v1
-- 章节结构：原告信息 → 被告信息 → 诉讼请求 → 事实与理由 → 证据和证据来源 → 结尾
-- ============================================
INSERT INTO `document_templates`
    (`document_type`, `template_name`, `template_json`, `field_schema`, `template_version`, `enabled`)
SELECT * FROM (
    SELECT
        'CIVIL_COMPLAINT' AS document_type,
        '民事起诉状模板' AS template_name,
        '{
  "title": "民事起诉状",
  "sections": [
    { "type": "PLAINTIFF_INFO",     "title": "原告信息",       "contentType": "FIELDS", "fields": ["name", "gender", "idNumber", "address", "phone", "legalRepresentative"] },
    { "type": "DEFENDANT_INFO",     "title": "被告信息",       "contentType": "FIELDS", "fields": ["name", "gender", "idNumber", "address", "phone", "legalRepresentative"] },
    { "type": "LITIGATION_CLAIMS",  "title": "诉讼请求",       "contentType": "LIST" },
    { "type": "FACTS_AND_REASONS",  "title": "事实与理由",     "contentType": "PARAGRAPH" },
    { "type": "EVIDENCE_LIST",      "title": "证据和证据来源", "contentType": "LIST" },
    { "type": "CLOSING",            "title": "结尾",           "contentType": "PARAGRAPH" }
  ]
}' AS template_json,
        '{
  "fields": [
    { "key": "plaintiff.name",                 "label": "原告姓名/名称",          "requiredLevel": "REQUIRED",    "section": "PLAINTIFF_INFO" },
    { "key": "plaintiff.gender",               "label": "原告性别",               "requiredLevel": "OPTIONAL",    "section": "PLAINTIFF_INFO" },
    { "key": "plaintiff.idNumber",             "label": "原告身份证号码/统一社会信用代码", "requiredLevel": "RECOMMENDED", "section": "PLAINTIFF_INFO" },
    { "key": "plaintiff.address",              "label": "原告住所地",             "requiredLevel": "RECOMMENDED", "section": "PLAINTIFF_INFO" },
    { "key": "plaintiff.phone",                "label": "原告联系方式",           "requiredLevel": "OPTIONAL",    "section": "PLAINTIFF_INFO" },
    { "key": "plaintiff.legalRepresentative",  "label": "原告法定代表人（单位原告时）", "requiredLevel": "OPTIONAL", "section": "PLAINTIFF_INFO" },
    { "key": "defendant.name",                 "label": "被告姓名/名称",          "requiredLevel": "REQUIRED",    "section": "DEFENDANT_INFO" },
    { "key": "defendant.gender",               "label": "被告性别",               "requiredLevel": "OPTIONAL",    "section": "DEFENDANT_INFO" },
    { "key": "defendant.idNumber",             "label": "被告身份证号码/统一社会信用代码", "requiredLevel": "RECOMMENDED", "section": "DEFENDANT_INFO" },
    { "key": "defendant.address",              "label": "被告住所地",             "requiredLevel": "RECOMMENDED", "section": "DEFENDANT_INFO" },
    { "key": "defendant.phone",                "label": "被告联系方式",           "requiredLevel": "OPTIONAL",    "section": "DEFENDANT_INFO" },
    { "key": "defendant.legalRepresentative",  "label": "被告法定代表人（单位被告时）", "requiredLevel": "OPTIONAL", "section": "DEFENDANT_INFO" },
    { "key": "claims.items",                   "label": "具体诉讼请求及金额",     "requiredLevel": "REQUIRED",    "source": "caseFact+userInput" },
    { "key": "claims.amountBasis",             "label": "请求金额计算依据",       "requiredLevel": "RECOMMENDED", "source": "caseFact" },
    { "key": "facts.disputeProcess",           "label": "纠纷发生经过（事实与理由）", "requiredLevel": "REQUIRED", "source": "caseFact" },
    { "key": "court.name",                     "label": "受诉法院名称",           "requiredLevel": "RECOMMENDED", "source": "userInput" },
    { "key": "evidence.items",                 "label": "相关证据材料",           "requiredLevel": "RECOMMENDED", "source": "caseEvidence" }
  ],
  "rules": {
    "missingFieldPolicy": "REQUIRED缺失时向用户追问；用户选择跳过则使用【待补充】占位符标记，不得编造",
    "placeholder": "【待补充：{fieldLabel}】",
    "closingTemplate": "此致【待补充：受诉法院名称】人民法院具状人：【待补充：原告签名】年月日"
  }
}' AS field_schema,
        1 AS template_version,
        1 AS enabled
) AS seed
WHERE NOT EXISTS (
    SELECT 1 FROM `document_templates`
    WHERE `document_type` = 'CIVIL_COMPLAINT'
);

-- ============================================
-- 种子数据 3：民事答辩状（CIVIL_DEFENSE）v1
-- 章节结构：答辩人信息 → 被答辩人（原告）信息 → 案由与案件来源 → 答辩请求 → 事实与理由 → 证据和证据来源 → 结尾
-- 注意：答辩状立场是被告方，原告信息为被答辩人
-- ============================================
INSERT INTO `document_templates`
    (`document_type`, `template_name`, `template_json`, `field_schema`, `template_version`, `enabled`)
SELECT * FROM (
    SELECT
        'CIVIL_DEFENSE' AS document_type,
        '民事答辩状模板' AS template_name,
        '{
  "title": "民事答辩状",
  "sections": [
    { "type": "DEFENDANT_INFO",     "title": "答辩人信息",     "contentType": "FIELDS", "fields": ["name", "gender", "idNumber", "address", "phone", "legalRepresentative"] },
    { "type": "PLAINTIFF_INFO",     "title": "被答辩人（原告）信息", "contentType": "FIELDS", "fields": ["name", "gender", "idNumber", "address", "phone", "legalRepresentative"] },
    { "type": "CASE_BACKGROUND",    "title": "案由与案件来源", "contentType": "PARAGRAPH" },
    { "type": "DEFENSE_REQUESTS",   "title": "答辩请求",       "contentType": "LIST" },
    { "type": "FACTS_AND_REASONS",  "title": "事实与理由",     "contentType": "PARAGRAPH" },
    { "type": "EVIDENCE_LIST",      "title": "证据和证据来源", "contentType": "LIST" },
    { "type": "CLOSING",            "title": "结尾",           "contentType": "PARAGRAPH" }
  ]
}' AS template_json,
        '{
  "fields": [
    { "key": "defendant.name",                 "label": "答辩人姓名/名称",        "requiredLevel": "REQUIRED",    "section": "DEFENDANT_INFO" },
    { "key": "defendant.gender",               "label": "答辩人性别",             "requiredLevel": "OPTIONAL",    "section": "DEFENDANT_INFO" },
    { "key": "defendant.idNumber",             "label": "答辩人身份证号码/统一社会信用代码", "requiredLevel": "RECOMMENDED", "section": "DEFENDANT_INFO" },
    { "key": "defendant.address",              "label": "答辩人住所地",           "requiredLevel": "RECOMMENDED", "section": "DEFENDANT_INFO" },
    { "key": "defendant.phone",                "label": "答辩人联系方式",         "requiredLevel": "OPTIONAL",    "section": "DEFENDANT_INFO" },
    { "key": "defendant.legalRepresentative",  "label": "答辩人法定代表人（单位答辩人时）", "requiredLevel": "OPTIONAL", "section": "DEFENDANT_INFO" },
    { "key": "plaintiff.name",                 "label": "被答辩人（原告）姓名/名称", "requiredLevel": "RECOMMENDED", "section": "PLAINTIFF_INFO" },
    { "key": "case.caseNo",                    "label": "案号（如已收到起诉状副本）", "requiredLevel": "RECOMMENDED", "source": "userInput" },
    { "key": "case.claimsSummary",             "label": "原告的诉讼请求概要",     "requiredLevel": "RECOMMENDED", "source": "userInput" },
    { "key": "defense.requests",               "label": "答辩请求（如请求驳回原告全部诉讼请求）", "requiredLevel": "REQUIRED", "source": "userInput" },
    { "key": "defense.factBasis",              "label": "答辩所依据的事实与理由", "requiredLevel": "REQUIRED",    "source": "caseFact+userInput" },
    { "key": "evidence.items",                 "label": "相关证据材料",           "requiredLevel": "OPTIONAL",    "source": "caseEvidence" }
  ],
  "rules": {
    "missingFieldPolicy": "REQUIRED缺失时向用户追问；用户选择跳过则使用【待补充】占位符标记，不得编造",
    "placeholder": "【待补充：{fieldLabel}】",
    "defenseStance": "答辩状以被告立场行文：针对原告的诉讼请求逐项答辩，指出其事实不清、证据不足或法律适用错误之处"
  }
}' AS field_schema,
        1 AS template_version,
        1 AS enabled
) AS seed
WHERE NOT EXISTS (
    SELECT 1 FROM `document_templates`
    WHERE `document_type` = 'CIVIL_DEFENSE'
);
