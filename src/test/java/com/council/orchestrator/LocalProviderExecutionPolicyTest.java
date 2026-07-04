package com.council.orchestrator;

import com.council.config.CouncilProperties;
import com.council.config.ProviderMode;
import com.council.provider.LlmAdapter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LocalProviderExecutionPolicyTest {

    @Test
    void localOnlyDefaultsToSequentialExecution() {
        LocalProviderExecutionPolicy.Decision decision =
                new LocalProviderExecutionPolicy(new CouncilProperties.OrchestratorConfig())
                        .decide(ProviderMode.LOCAL_ONLY);

        assertEquals("sequential", decision.modeValue());
        assertEquals(1, decision.localConcurrencyLimit());
    }

    @Test
    void freeFirstDefaultsToSmallCohortExecution() {
        CouncilProperties.OrchestratorConfig config = new CouncilProperties.OrchestratorConfig();
        config.setLocalMaxConcurrency(2);
        config.setLocalCohortSize(2);

        LocalProviderExecutionPolicy.Decision decision =
                new LocalProviderExecutionPolicy(config).decide(ProviderMode.FREE_FIRST);

        assertEquals("small_cohort", decision.modeValue());
        assertEquals(2, decision.localConcurrencyLimit());
    }

    @Test
    void explicitParallelModeUsesConfiguredLocalConcurrency() {
        CouncilProperties.OrchestratorConfig config = new CouncilProperties.OrchestratorConfig();
        config.setLocalExecutionMode("parallel");
        config.setLocalMaxConcurrency(4);
        config.setLocalCohortSize(1);

        LocalProviderExecutionPolicy.Decision decision =
                new LocalProviderExecutionPolicy(config).decide(ProviderMode.LOCAL_ONLY);

        assertEquals("parallel", decision.modeValue());
        assertEquals(4, decision.localConcurrencyLimit());
    }

    @Test
    void localProviderIsThrottledWhenLimitIsAlreadyReached() {
        CouncilProperties.OrchestratorConfig config = new CouncilProperties.OrchestratorConfig();
        config.setLocalExecutionMode("sequential");
        LocalProviderExecutionPolicy.Decision decision =
                new LocalProviderExecutionPolicy(config).decide(ProviderMode.LOCAL_ONLY);

        assertFalse(decision.canSubmit(adapter("ollama-deepseek"), List.of(adapter("ollama-qwen-coder"))));
        assertTrue(decision.canSubmit(adapter("blackbox-gpt55"), List.of(adapter("ollama-qwen-coder"))));
    }

    @Test
    void malformedModeFallsBackToProviderModeDefault() {
        CouncilProperties.OrchestratorConfig config = new CouncilProperties.OrchestratorConfig();
        config.setLocalExecutionMode("not-a-mode");

        LocalProviderExecutionPolicy.Decision decision =
                new LocalProviderExecutionPolicy(config).decide(ProviderMode.LOCAL_ONLY);

        assertEquals("sequential", decision.modeValue());
    }

    private LlmAdapter adapter(String providerId) {
        LlmAdapter adapter = mock(LlmAdapter.class);
        when(adapter.providerName()).thenReturn(providerId);
        return adapter;
    }
}
