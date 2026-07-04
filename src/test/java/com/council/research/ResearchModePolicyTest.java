package com.council.research;

import com.council.config.CouncilProperties;
import com.council.config.ProviderMode;
import com.council.config.ResearchMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ResearchModePolicyTest {

    @Test
    void localOnlyAutoUsesPromptOnlyAndDoesNotRequireTavily() {
        CouncilProperties properties = new CouncilProperties();
        properties.setProviderMode(ProviderMode.LOCAL_ONLY);
        properties.getResearch().setApiKey("test-key");

        ResearchModePolicy.Decision decision = new ResearchModePolicy(properties).decide();

        assertEquals("prompt_only", decision.modeValue());
        assertFalse(decision.externalAllowed());
        assertEquals("External research skipped: research mode is prompt_only",
                decision.externalSkippedReason());
    }

    @Test
    void freeFirstAutoUsesMixedWhenTavilyKeyExists() {
        CouncilProperties properties = new CouncilProperties();
        properties.setProviderMode(ProviderMode.FREE_FIRST);
        properties.getResearch().setApiKey("test-key");

        ResearchModePolicy.Decision decision = new ResearchModePolicy(properties).decide();

        assertEquals("mixed", decision.modeValue());
        assertTrue(decision.externalAllowed());
        assertNull(decision.externalSkippedReason());
    }

    @Test
    void localOnlyCanExplicitlyAllowExternalResearch() {
        CouncilProperties properties = new CouncilProperties();
        properties.setProviderMode(ProviderMode.LOCAL_ONLY);
        properties.getResearch().setMode(ResearchMode.MIXED);
        properties.getResearch().setExternalResearchEnabled(true);
        properties.getResearch().setApiKey("test-key");

        ResearchModePolicy.Decision decision = new ResearchModePolicy(properties).decide();

        assertEquals("mixed", decision.modeValue());
        assertTrue(decision.externalAllowed());
    }

    @Test
    void missingKeySurfacesExternalResearchReason() {
        CouncilProperties properties = new CouncilProperties();
        properties.setProviderMode(ProviderMode.FREE_FIRST);
        properties.getResearch().setApiKey("");

        ResearchModePolicy.Decision decision = new ResearchModePolicy(properties).decide();

        assertEquals("mixed", decision.modeValue());
        assertFalse(decision.externalAllowed());
        assertEquals("External research unavailable: TAVILY_API_KEY not configured",
                decision.externalSkippedReason());
    }
}
