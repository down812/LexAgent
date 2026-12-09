package org.lexagent.Enum;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 文书审核状态枚举（V3.0）
 * 独立于文书业务状态维护，系统审核通过不代表用户确认，更不代表律师审核通过
 */
@Getter
@AllArgsConstructor
public enum DocumentReviewStatusEnum {
    PENDING("PENDING", "待审核"),
    PASSED("PASSED", "审核通过"),
    RISK_EXISTS("RISK_EXISTS", "存在风险"),
    FAILED("FAILED", "审核失败");

    private final String code;
    private final String name;

    public static DocumentReviewStatusEnum fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (DocumentReviewStatusEnum status : values()) {
            if (status.code.equals(code)) {
                return status;
            }
        }
        return null;
    }
}
