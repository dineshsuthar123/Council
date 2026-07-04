package com.council.research;

import com.council.config.CouncilProperties;
import com.council.config.ProviderMode;
import com.council.config.ResearchMode;

/**
 * Resolves research retrieval behavior from provider posture and operator config.
 */
final class ResearchModePolicy {

    private final CouncilProperties properties;

    ResearchModePolicy(CouncilProperties properties) {
        this.properties = properties == null ? new CouncilProperties() : properties;
    }

    Decision decide() {
        ProviderMode providerMode = ProviderMode.safe(properties.getProviderMode());
        CouncilProperties.ResearchConfig research = properties.getResearch();
        ResearchMode configured = research == null ? ResearchMode.AUTO : research.getMode();
        boolean enabled = research == null || research.isEnabled();
        boolean externalFlag = research == null || research.isExternalResearchEnabled();
        boolean hasKey = research != null && research.getApiKey() != null && !research.getApiKey().isBlank();

        ResearchMode effective = configured;
        if (configured == ResearchMode.AUTO) {
            effective = providerMode == ProviderMode.LOCAL_ONLY ? ResearchMode.PROMPT_ONLY : ResearchMode.MIXED;
        }

        boolean externalAllowed = enabled
                && hasKey
                && effective != ResearchMode.PROMPT_ONLY
                && (providerMode != ProviderMode.LOCAL_ONLY || externalFlag);
        String skippedReason = null;
        if (!externalAllowed && effective != ResearchMode.PROMPT_ONLY) {
            if (!enabled) {
                skippedReason = "External research unavailable: research mode disabled";
            } else if (!hasKey) {
                skippedReason = "External research unavailable: TAVILY_API_KEY not configured";
            } else if (providerMode == ProviderMode.LOCAL_ONLY && !externalFlag) {
                skippedReason = "External research skipped: local_only mode keeps network research disabled by default";
            }
        } else if (effective == ResearchMode.PROMPT_ONLY) {
            skippedReason = "External research skipped: research mode is prompt_only";
        }

        return new Decision(effective, externalAllowed, skippedReason);
    }

    record Decision(ResearchMode mode, boolean externalAllowed, String externalSkippedReason) {
        String modeValue() {
            return mode.configValue();
        }
    }
}
