package com.council.config;

import java.util.Locale;

/**
 * Research retrieval posture for prompt evidence vs external search.
 */
public enum ResearchMode {
    AUTO,
    PROMPT_ONLY,
    EXTERNAL,
    MIXED;

    public static ResearchMode safe(ResearchMode mode) {
        return mode == null ? AUTO : mode;
    }

    public String configValue() {
        return name().toLowerCase(Locale.ROOT);
    }
}
