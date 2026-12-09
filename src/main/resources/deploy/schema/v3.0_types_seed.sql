-- ============================================
-- LexAgent V3.0 文书类型字典表（管理员自定义模板支持）
-- 新增：document_types —— 文书类型不再硬编码于枚举，
--       意图识别规则关键词与 LLM 提示词均从本表动态加载
-- 说明：3 种内置类型作为种子迁移；管理员可新增自定义类型
-- ============================================

USE `lex_agent`;

CREATE TABLE IF NOT EXISTS `document_types` (
    `id`             bigint        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `type_code`      varchar(100)  NOT NULL COMMENT '类型编码（全局唯一，创建后不可修改）',
    `type_name`      varchar(255)  NOT NULL COMMENT '类型中文名',
    `intent_keywords` varchar(500)          DEFAULT NULL COMMENT '意图识别关键词（逗号分隔）',
    `description`    varchar(500)           DEFAULT NULL COMMENT '类型说明（注入 LLM 意图提示词）',
    `enabled`        tinyint                DEFAULT 1 COMMENT '是否启用(0停用/1启用)',
    `sort`           int                    DEFAULT 0 COMMENT '排序（越小越靠前）',
    `builtin`        tinyint                DEFAULT 0 COMMENT '内置类型(0自定义/1内置，内置类型仅可编辑不可删除)',
    `created_at`     datetime               DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`     datetime               DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_doc_type_code` (`type_code`),
    KEY `idx_doc_type_enabled` (`enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文书类型字典表';

-- ============================================
-- 种子数据：3 种内置类型（幂等插入）
-- ============================================
INSERT INTO `document_types`
    (`type_code`, `type_name`, `intent_keywords`, `description`, `enabled`, `sort`, `builtin`)
SELECT * FROM (
    SELECT
        'LABOR_ARBITRATION_APPLICATION' AS type_code,
        '劳动仲裁申请书' AS type_name,
        '劳动仲裁申请书,仲裁申请书,劳动仲裁申请,申请仲裁,劳动仲裁' AS intent_keywords,
        '用于向劳动人事争议仲裁委员会申请仲裁的场景（劳动报酬/违法解除/经济补偿等劳动争议）' AS description,
        1 AS enabled, 1 AS sort, 1 AS builtin
) AS seed
WHERE NOT EXISTS (SELECT 1 FROM `document_types` WHERE `type_code` = 'LABOR_ARBITRATION_APPLICATION');

INSERT INTO `document_types`
    (`type_code`, `type_name`, `intent_keywords`, `description`, `enabled`, `sort`, `builtin`)
SELECT * FROM (
    SELECT
        'CIVIL_COMPLAINT' AS type_code,
        '民事起诉状' AS type_name,
        '民事起诉状,起诉状,起诉书,我要起诉,提起诉讼' AS intent_keywords,
        '用于向人民法院提起民事诉讼的场景（合同纠纷/借贷纠纷/侵权责任等民事案件）' AS description,
        1 AS enabled, 2 AS sort, 1 AS builtin
) AS seed
WHERE NOT EXISTS (SELECT 1 FROM `document_types` WHERE `type_code` = 'CIVIL_COMPLAINT');

INSERT INTO `document_types`
    (`type_code`, `type_name`, `intent_keywords`, `description`, `enabled`, `sort`, `builtin`)
SELECT * FROM (
    SELECT
        'CIVIL_DEFENSE' AS type_code,
        '民事答辩状' AS type_name,
        '民事答辩状,答辩状,我要答辩' AS intent_keywords,
        '用于被告方针对起诉状副本进行答辩的场景（被告立场行文）' AS description,
        1 AS enabled, 3 AS sort, 1 AS builtin
) AS seed
WHERE NOT EXISTS (SELECT 1 FROM `document_types` WHERE `type_code` = 'CIVIL_DEFENSE');
