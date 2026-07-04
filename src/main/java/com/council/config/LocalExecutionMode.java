package com.council.config;

import java.util.Locale;

/**
 * Execution posture for local model runtimes that share constrained GPU/CPU resources.
 */
public enum LocalExecutionMode {
    SEQUENTIAL,
    SMALL_COHORT,
    PARALLEL;

    public static LocalExecutionMode safe(LocalExecutionMode mode) {
        return mode == null ? SMALL_COHORT : mode;
    }

    public String configValue() {
        return name().toLowerCase(Locale.ROOT);
    }
}
