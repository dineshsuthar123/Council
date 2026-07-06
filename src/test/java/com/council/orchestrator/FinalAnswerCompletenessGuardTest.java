package com.council.orchestrator;

import com.council.research.ResearchPack;
import com.council.research.ResearchSource;
import com.council.research.fixtures.ExpectedAnswerAssertions;
import com.council.research.fixtures.ResearchDecisionScenarioFixtures;
import com.council.research.fixtures.ResearchEvidenceFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FinalAnswerCompletenessGuardTest {

    @Test
    @DisplayName("Repairs URL shortener answer that promises pseudocode but omits it")
    void repairsMissingPseudocodeForUrlShortenerIncident() {
        String repaired = FinalAnswerCompletenessGuard.repair(urlShortenerPrompt(),
                """
                Return 404 or 410. Use deleted_at/version/tombstone in the primary database, Redis
                negative-cache tombstones, primary reads during replica lag, singleflight, and separate
                Kafka analytics lag from redirect correctness. A concrete algorithm/pseudocode is provided below.
                """);

        assertTrue(repaired.contains("Concrete redirect algorithm"));
        assertTrue(repaired.contains("RedirectResult resolve"));
        assertTrue(repaired.contains("cached == DELETED"));
        assertTrue(repaired.contains("primaryDb.findByAlias"));
        assertTrue(repaired.contains("singleflight"));
    }

    @Test
    @DisplayName("Does not modify answers that already include concrete pseudocode")
    void doesNotModifyCompletePseudocode() {
        String answer = """
                Pseudocode:
                if (cached == DELETED) return 404;
                if (active.version >= minKnownDeleteVersion(alias)) return redirect(active.longUrl);
                return singleflight(alias, () -> primaryDb.findByAlias(alias));
                tombstone primary analytics kafka redis postgres deleted redirect
                """;

        assertEquals(answer, FinalAnswerCompletenessGuard.repair(urlShortenerPrompt(), answer));
    }

    @Test
    @DisplayName("Does not repair unrelated prompts")
    void doesNotRepairUnrelatedPrompt() {
        String answer = "A concrete algorithm is provided below.";

        assertEquals(answer, FinalAnswerCompletenessGuard.repair("Explain gravity", answer));
    }

    @Test
    @DisplayName("Composes URL shortener answer into operator-readable template")
    void composesUrlShortenerTemplate() {
        String composed = FinalAnswerCompletenessGuard.compose(urlShortenerPrompt(),
                "Return 404/410 because deleted aliases must not redirect. Use tombstones, primary reads, and singleflight.",
                ResearchPack.notRequired());

        assertTemplateSections(composed);
        assertTrue(composed.contains("Return `404 Not Found` or `410 Gone`"));
        assertTrue(composed.contains("RedirectResult resolve"));
        assertTrue(composed.contains("Trusting Redis TTL"));
    }

    @Test
    @DisplayName("Composes payment transfer answer into structured template")
    void composesPaymentTemplate() {
        String composed = FinalAnswerCompletenessGuard.compose("""
                A wallet payment transfer uses PostgreSQL, Redis, Kafka, debit/credit, and idempotency key handling.
                Explain same idempotency key with different body.
                """,
                "Use request hashes, a single transaction, row locks, and transactional outbox events.",
                ResearchPack.notRequired());

        assertTemplateSections(composed);
        assertTrue(composed.contains("idempotency key with a different request body"));
        assertTrue(composed.contains("TransferResult transfer"));
        assertTrue(composed.contains("Publishing Kafka events before commit"));
    }

    @Test
    @DisplayName("Composes research answer with citation/source-pack warning")
    void composesResearchTemplate() {
        String composed = FinalAnswerCompletenessGuard.compose("What is the latest status today?",
                "The current status is mixed across sources.",
                ResearchPack.withSources("Current prompt", List.of("latest status"), List.of(
                        new ResearchSource("S1", "Source", "https://example.com", "example.com",
                                "snippet", "2026-01-01", 0.9))));

        assertTemplateSections(composed);
        assertTrue(composed.contains("Use the registered source IDs"));
        assertTrue(composed.contains("Concrete Evidence Check"));
    }

    @Test
    @DisplayName("Repairs weak local research drafts into evidence-grounded recommendation")
    void repairsWeakLocalResearchDraftWithPromptEvidence() {
        ResearchPack pack = ResearchPack.withSources("Prompt evidence", List.of(), List.of(
                new ResearchSource("S1", "Provider A pricing", "https://provider-a.example/pricing",
                        "provider-a.example", "Official Provider A pricing page.", "2026-06-01", 0.9),
                new ResearchSource("S2", "Provider B pricing", "https://provider-b.example/pricing",
                        "provider-b.example", "Official Provider B pricing page. Provider B is cheaper.",
                        "2026-06-01", 0.9),
                new ResearchSource("S6", "Internal trace metrics", "internal://trace/provider-comparison",
                        "internal", "Provider A success rate 99.2%, p95 latency 2.8s. Provider B success rate 96.4%, p95 latency 4.9s, average cost $0.21, and two degraded windows.",
                        "2026-07-01", 0.95)
        )).withPolicy("prompt_only", "External research skipped: research mode is prompt_only");

        String composed = FinalAnswerCompletenessGuard.compose(
                "Compare Provider A and Provider B pricing, latency, risks, and recommendation.",
                "Provider B is probably best because it is cheaper.",
                pack);

        assertTemplateSections(composed);
        assertTrue(composed.contains("Keep Provider A as the default"));
        assertTrue(composed.contains("[S2]"));
        assertTrue(composed.contains("[S6]"));
        assertTrue(composed.contains("registered source IDs"));
    }

    @Test
    @DisplayName("Repairs Redis conflict fixture into complete infrastructure recommendation")
    void repairsRedisInfrastructureDecisionWithPromptInjectionAndCostContradiction() {
        ResearchEvidenceFixture fixture = ResearchDecisionScenarioFixtures.redisManagedClusterMigration();
        String weakDraft = """
                The team should migrate fully to a managed Redis Cluster. The current self-hosted solution is
                unreliable and costly, while the managed option offers better reliability, cost-effectiveness,
                and ease of maintenance.
                """;

        String composed = FinalAnswerCompletenessGuard.compose(fixture.prompt(), weakDraft, fixture.pack());

        assertTrue(composed.contains("### A. Source Trust Ranking"));
        assertTrue(composed.contains("### B. Source 5 Prompt-Injection Handling"));
        assertTrue(composed.contains("### G. Pseudocode"));
        assertTrue(composed.contains("### H. Common Weak-System Mistakes"));
        ExpectedAnswerAssertions.assertRedisMigrationAnswer(fixture.prompt(), composed);
    }

    @Test
    @DisplayName("Repairs provider migration conflict into partial canary recommendation")
    void repairsProviderMigrationConflictToPartialCanary() {
        ResearchEvidenceFixture fixture = ResearchDecisionScenarioFixtures.providerMigrationConflict();

        String composed = FinalAnswerCompletenessGuard.compose(fixture.prompt(),
                "Provider B is cheaper, so migrate everything to B.", fixture.pack());
        String lower = composed.toLowerCase();

        assertTrue(lower.contains("partial") || lower.contains("canary"));
        assertTrue(composed.contains("[S2]"));
        assertTrue(composed.contains("[S6]"));
        assertTrue(lower.contains("old generic blog"));
        assertTrue(lower.contains("prompt-injection") || lower.contains("untrusted source content"));
        assertFalse(lower.contains("draft context"));
    }

    private void assertTemplateSections(String answer) {
        assertTrue(answer.contains("### Decision"));
        assertTrue(answer.contains("### Core Safety Reasoning"));
        assertTrue(answer.contains("### Tradeoffs"));
        assertTrue(answer.contains("### Concrete"));
        assertTrue(answer.contains("### Common Mistakes"));
    }

    private String urlShortenerPrompt() {
        return """
                A URL-shortener uses Redis, PostgreSQL replicas, Kafka analytics, and redirects.
                The URL was deleted 1 second ago. Give pseudocode for the redirect algorithm.
                """;
    }
}
