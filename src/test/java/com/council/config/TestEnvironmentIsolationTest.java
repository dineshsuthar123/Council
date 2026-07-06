package com.council.config;

import com.council.provider.ollama.OllamaProviderProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class TestEnvironmentIsolationTest {

    @Autowired
    private CouncilProperties councilProperties;

    @Autowired
    private OllamaProviderProperties ollamaProperties;

    @Test
    @DisplayName("Default tests use deterministic provider and research settings")
    void defaultTestsUseDeterministicProviderAndResearchSettings() {
        assertEquals(ProviderMode.FREE_FIRST, councilProperties.getProviderMode());
        assertEquals(ResearchMode.AUTO, councilProperties.getResearch().getMode());
        assertTrue(councilProperties.getResearch().isExternalResearchEnabled());
        assertEquals("", councilProperties.getResearch().getApiKey());

        assertFalse(ollamaProperties.isEnabled(), "normal tests must not require local Ollama");
        assertFalse(ollamaProperties.getPreflight().isEnabled(), "normal tests must not run Ollama preflight");
        assertTrue(councilProperties.getProviders().values().stream().noneMatch(CouncilProperties.ProviderConfig::isUsable),
                "normal tests must not depend on live or paid provider keys");
    }
}
