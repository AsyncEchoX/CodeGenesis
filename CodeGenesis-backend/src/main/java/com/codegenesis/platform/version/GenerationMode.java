package com.codegenesis.platform.version;

import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;

/** One operation owns the entire retry budget, including failed checks and failed reviews. */
public enum GenerationMode {
    FAST(1), SMART(3), TEAM(3);

    private final int attempts;

    GenerationMode(int attempts) {
        this.attempts = attempts;
    }

    int attempts() {
        return attempts;
    }

    static GenerationMode parse(String value) {
        if (value == null || value.isBlank()) return FAST;
        try {
            return valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "生成模式无效，请重新选择");
        }
    }
}
