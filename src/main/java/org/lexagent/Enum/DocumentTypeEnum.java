package org.lexagent.Enum;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 法律文书类型枚举（V3.0）
 * 首期支持三类文书，后续可扩展律师函、民事调解协议、证据目录等
 */
@Getter
@AllArgsConstructor
public enum DocumentTypeEnum {
    LABOR_ARBITRATION_APPLICATION("LABOR_ARBITRATION_APPLICATION", "劳动仲裁申请书", "P0"),
    CIVIL_COMPLAINT("CIVIL_COMPLAINT", "民事起诉状", "P1"),
    CIVIL_DEFENSE("CIVIL_DEFENSE", "民事答辩状", "P1");

    /** 文书类型编码 */
    private final String code;
    /** 文书中文名称 */
    private final String name;
    /** 优先级 */
    private final String priority;

    /**
     * 根据编码解析枚举，未匹配返回 null
     */
    public static DocumentTypeEnum fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (DocumentTypeEnum type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        return null;
    }
}
