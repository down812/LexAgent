package org.lexagent.Enum;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 文书版本变更类型枚举（V3.0）
 */
@Getter
@AllArgsConstructor
public enum DocumentChangeTypeEnum {
    AI_GENERATE("AI_GENERATE", "AI 生成"),
    AI_MODIFY("AI_MODIFY", "AI 修改"),
    USER_EDIT("USER_EDIT", "用户编辑"),
    USER_CONFIRM("USER_CONFIRM", "用户确认"),
    RESTORE("RESTORE", "版本恢复");

    private final String code;
    private final String name;

    public static DocumentChangeTypeEnum fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (DocumentChangeTypeEnum type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        return null;
    }
}
