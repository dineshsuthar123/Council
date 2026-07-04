package com.council.orchestrator;

import com.council.research.ResearchPack;
import com.council.research.ResearchSource;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EvidenceGroundedSynthesizerLocalModeTest {

    @Test
    void weakLocalResearchDraftIsRepairedFromPromptEvidence() {
        ResearchPack evidence = ResearchPack.withSources("Prompt-provided comparison evidence", List.of(), List.of(
                new ResearchSource("S2", "Provider B pricing", "https://provider-b.example/pricing",
                        "provider-b.example", "Provider B is cheaper for output tokens.",
                        "2026-07-01", 0.90),
                new ResearchSource("S6", "Internal trace metrics", "internal://trace/providers",
                        "internal", "Provider A success rate 99.2%, p95 latency 2.8s. Provider B success rate 96.4%, p95 latency 4.9s and two degraded windows.",
                        "2026-07-03", 0.95)
        )).withPolicy("prompt_only", "External research skipped: research mode is prompt_only");

        String answer = FinalAnswerCompletenessGuard.compose(
                "Compare Provider A and Provider B pricing, latency, reliability, and recommendation.",
                "Provider B is cheaper, so use B.",
                evidence);

        assertTrue(answer.contains("Keep Provider A as the default"));
        assertTrue(answer.contains("[S2]"));
        assertTrue(answer.contains("[S6]"));
        assertTrue(answer.contains("prompt-injection text"));
    }
}
