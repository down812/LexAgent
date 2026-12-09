package org.lexagent.Enum;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 法律文书状态枚举（V3.0）
 * 注意：文书状态与审核状态(review_status)分开维护，不能混为一谈
 */
@Getter
@AllArgsConstructor
public enum DocumentStatusEnum {
    GENERATING("GENERATING", "生成中", "AI 正在生成文书"),
    NEEDS_INFO("NEEDS_INFO", "待补充", "存在重要缺失信息"),
    REVIEWING("REVIEWING", "待审核", "正在进行文书审核"),
    DRAFT("DRAFT", "草稿", "文书已生成，可继续编辑"),
    CONFIRMED("CONFIRMED", "已确认", "用户确认当前版本"),
    ARCHIVED("ARCHIVED", "已归档", "文书已归档"),
    FAILED("FAILED", "生成失败", "文书生成失败");

    private final String code;
    private final String name;
    private final String desc;

    public static DocumentStatusEnum fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (DocumentStatusEnum status : values()) {
            if (status.code.equals(code)) {
                return status;
            }
        }
        return null;
    }

    /**
     * 可继续编辑的状态集合（归档与失败状态不允许编辑）
     */
    public static List<String> editableStatuses() {
        return Arrays.asList(NEEDS_INFO.code, REVIEWING.code, DRAFT.code, CONFIRMED.code);
    }
}
