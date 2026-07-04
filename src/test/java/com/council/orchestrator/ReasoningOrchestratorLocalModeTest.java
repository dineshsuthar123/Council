package com.council.orchestrator;

import com.council.config.CouncilProperties;
import com.council.config.ProviderMode;
import com.council.critic.CriticEngine;
import com.council.judge.DeterministicJudge;
import com.council.judge.PromptClassifier;
import com.council.judge.SpecificityScorer;
import com.council.metrics.OrchestrationMetrics;
import com.council.model.DraftRequest;
import com.council.model.DraftResult;
import com.council.provider.LlmAdapter;
import com.council.provider.ProviderRegistry;
import com.council.provider.routing.ProviderConcurrencyLimiter;
import com.council.provider.routing.ProviderSelectionStrategy;
import com.council.research.ResearchPromptAugmenter;
import com.council.research.ResearchService;
import com.council.synthesizer.SynthesizerEngine;
import com.council.trace.TraceService;
import com.council.verifier.VerifierEngine;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReasoningOrchestratorLocalModeTest {

    @Test
    void localOnlySequentialModeRunsOnlyOneOllamaProviderAtATime() {
        CouncilProperties properties = new CouncilProperties();
        properties.setProviderMode(ProviderMode.LOCAL_ONLY);
        properties.getOrchestrator().setLocalExecutionMode("sequential");
        properties.getOrchestrator().setLocalBetweenModelDelayMs(0);
        properties.getOrchestrator().setDraftTimeoutSeconds(5);
        properties.getOrchestrator().setRequestTimeoutSeconds(5);
        properties.getOrchestrator().setPerProviderDeadlineSeconds(5);
        properties.getOrchestrator().setLocalOnlyDraftTimeoutSeconds(5);
        properties.getOrchestrator().setLocalOnlyRequestTimeoutSeconds(5);
        properties.getOrchestrator().setLocalOnlyPerProviderDeadlineSeconds(5);

        ReasoningOrchestrator orchestrator = orchestrator(properties);
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maxActive = new AtomicInteger();
        List<LlmAdapter> providers = List.of(
                localAdapter("ollama-qwen-coder", active, maxActive),
                localAdapter("ollama-deepseek", active, maxActive),
                localAdapter("ollama-llama", active, maxActive));

        List<DraftResult> results = orchestrator.runDraftPhase(
                providers, DraftRequest.of("trace-local-sequential", "Explain local scheduling."));

        assertEquals(3, results.size());
        assertEquals(3, results.stream().filter(DraftResult::isSuccess).count());
        assertEquals(1, maxActive.get(), "local_only sequential mode must not fan out across Ollama models");
    }

    @Test
    void localOnlyTimeoutMessageIncludesSequentialRemediation() {
        CouncilProperties properties = new CouncilProperties();
        properties.setProviderMode(ProviderMode.LOCAL_ONLY);
        properties.getOrchestrator().setLocalExecutionMode("sequential");
        properties.getOrchestrator().setLocalBetweenModelDelayMs(0);
        properties.getOrchestrator().setDraftTimeoutSeconds(3);
        properties.getOrchestrator().setRequestTimeoutSeconds(3);
        properties.getOrchestrator().setPerProviderDeadlineSeconds(1);
        properties.getOrchestrator().setLocalOnlyDraftTimeoutSeconds(3);
        properties.getOrchestrator().setLocalOnlyRequestTimeoutSeconds(3);
        properties.getOrchestrator().setLocalOnlyPerProviderDeadlineSeconds(1);

        LlmAdapter slow = mock(LlmAdapter.class);
        when(slow.providerName()).thenReturn("ollama-gemma");
        when(slow.modelName()).thenReturn("gemma3:4b");
        when(slow.generateDraft(any())).thenAnswer(invocation -> {
            Thread.sleep(5_000);
            return DraftResult.success("ollama-gemma", "gemma3:4b",
                    "late", "late", List.of(), List.of(), 0.5, 5_000, "raw");
        });

        List<DraftResult> results = orchestrator(properties).runDraftPhase(
                List.of(slow), DraftRequest.of("trace-local-timeout", "slow local"));

        assertEquals(1, results.size());
        assertTrue(results.getFirst().isFailure());
        assertTrue(results.getFirst().failureDetails().safeMessage()
                .contains("COUNCIL_LOCAL_EXECUTION_MODE=sequential"));
    }

    private LlmAdapter localAdapter(String providerId, AtomicInteger active, AtomicInteger maxActive) {
        LlmAdapter adapter = mock(LlmAdapter.class);
        when(adapter.providerName()).thenReturn(providerId);
        when(adapter.modelName()).thenReturn(providerId + "-model");
        when(adapter.generateDraft(any())).thenAnswer(invocation -> {
            int now = active.incrementAndGet();
            maxActive.accumulateAndGet(now, Math::max);
            try {
                Thread.sleep(100);
                return DraftResult.success(providerId, providerId + "-model",
                        "local answer from " + providerId,
                        "summary", List.of(), List.of(), 0.72, 100, "raw");
            } finally {
                active.decrementAndGet();
            }
        });
        return adapter;
    }

    private ReasoningOrchestrator orchestrator(CouncilProperties properties) {
        ProviderRegistry registry = mock(ProviderRegistry.class);
        when(registry.providerMode()).thenReturn(properties.getProviderMode());
        return new ReasoningOrchestrator(
                registry,
                mock(CriticEngine.class),
                mock(VerifierEngine.class),
                mock(SynthesizerEngine.class),
                new DeterministicJudge(properties, new SpecificityScorer()),
                new PromptClassifier(),
                mock(TraceService.class),
                new OrchestrationMetrics(new SimpleMeterRegistry()),
                properties,
                mock(ProviderSelectionStrategy.class),
                new ProviderConcurrencyLimiter(),
                null,
                mock(ResearchService.class),
                new ResearchPromptAugmenter());
    }
}
