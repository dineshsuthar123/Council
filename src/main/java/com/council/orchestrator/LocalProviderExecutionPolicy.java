package com.council.orchestrator;

import com.council.config.CouncilProperties;
import com.council.config.LocalExecutionMode;
import com.council.config.ProviderMode;
import com.council.provider.LlmAdapter;

import java.util.Collection;
import java.util.Locale;

/**
 * Keeps local Ollama execution inside a laptop-friendly resource budget.
 */
public final class LocalProviderExecutionPolicy {

    private final CouncilProperties.OrchestratorConfig config;

    public LocalProviderExecutionPolicy(CouncilProperties.OrchestratorConfig config) {
        this.config = config == null ? new CouncilProperties.OrchestratorConfig() : config;
    }

    public Decision decide(ProviderMode providerMode) {
        ProviderMode safeMode = ProviderMode.safe(providerMode);
        LocalExecutionMode configured = configuredMode();
        LocalExecutionMode effectiveMode = configured != null
                ? configured
                : defaultModeFor(safeMode);
        int maxConcurrency = positive(config.getLocalMaxConcurrency(), 1);
        int cohortSize = positive(config.getLocalCohortSize(), 1);
        int delayMs = Math.max(0, config.getLocalBetweenModelDelayMs());
        int localLimit = switch (effectiveMode) {
            case SEQUENTIAL -> 1;
            case SMALL_COHORT -> Math.max(1, Math.min(maxConcurrency, cohortSize));
            case PARALLEL -> Math.max(1, maxConcurrency);
        };
        return new Decision(effectiveMode, localLimit, delayMs);
    }

    private LocalExecutionMode defaultModeFor(ProviderMode providerMode) {
        return providerMode == ProviderMode.LOCAL_ONLY
                ? LocalExecutionMode.SEQUENTIAL
                : LocalExecutionMode.SMALL_COHORT;
    }

    private LocalExecutionMode configuredMode() {
        String raw = config.getLocalExecutionMode();
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalExecutionMode.valueOf(raw.trim().replace('-', '_').toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private int positive(int value, int fallback) {
        return value > 0 ? value : fallback;
    }

    public record Decision(LocalExecutionMode mode, int localConcurrencyLimit, int betweenModelDelayMs) {
        boolean isLocal(LlmAdapter provider) {
            return provider != null && ProviderMode.isLocalProvider(provider.providerName());
        }

        boolean canSubmit(LlmAdapter provider, Collection<LlmAdapter> pendingProviders) {
            if (!isLocal(provider)) {
                return true;
            }
            long pendingLocal = pendingProviders == null ? 0 : pendingProviders.stream()
                    .filter(this::isLocal)
                    .count();
            return pendingLocal < localConcurrencyLimit;
        }

        public String modeValue() {
            return mode.configValue();
        }
    }
}
