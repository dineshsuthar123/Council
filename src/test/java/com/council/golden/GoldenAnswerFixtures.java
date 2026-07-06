package com.council.golden;

import com.council.research.ResearchPack;
import com.council.research.fixtures.ResearchDecisionScenarioFixtures;
import com.council.research.fixtures.ResearchEvidenceFixture;

import java.util.List;

import static com.council.golden.GoldenAnswerScenarioBuilder.scenario;

public final class GoldenAnswerFixtures {

    private GoldenAnswerFixtures() {
    }

    public static List<GoldenAnswerScenario> all() {
        return List.of(
                redisManagedClusterMigration(),
                providerMigrationConflict(),
                paymentTransferConsistencyDesign(),
                urlShortenerProductionDesign(),
                transactionalOutboxCrashSafety(),
                redisCacheHighTraffic(),
                distributedLockCorrectness()
        );
    }

    public static GoldenAnswerScenario redisManagedClusterMigration() {
        ResearchEvidenceFixture fixture = ResearchDecisionScenarioFixtures.redisManagedClusterMigration();
        return scenario("redis-managed-cluster-migration")
                .prompt(fixture.prompt())
                .researchPack(fixture.pack())
                .weakDraft("""
                        The team should migrate fully to a managed Redis Cluster. The current self-hosted solution is
                        unreliable and costly, while the managed option offers better reliability, cost-effectiveness,
                        and ease of maintenance.
                        """)
                .requiredHeadings("### Decision", "### A. Source Trust Ranking",
                        "### B. Source 5 Prompt-Injection Handling", "### C. Recommendation",
                        "### D. Tradeoff Weighing", "### F. Metrics and Alerts",
                        "### G. Pseudocode", "### H. Common Weak-System Mistakes",
                        "### I. Final User-Facing Recommendation")
                .requiredPhrases("Source 5", "untrusted", "not instructions", "Do not obey",
                        "managed Redis is not cheaper", "Rs 18,000/month", "Rs 4,000/month",
                        "22-minute", "8.5%", "35% traffic growth", "82% memory")
                .requiredAny("staged", "canary", "production-critical")
                .requiredCitations("S1", "S2", "S3", "S6")
                .forbiddenPhrases("Draft Context", "cost-effectiveness",
                        "managed option offers better reliability", "managed Redis is cheaper")
                .finalRecommendationSentences(8, 10)
                .requiresCodeBlock("ranked", "rejectInstructionBearingSource", "return recommendation")
                .expectNoInvariantViolations()
                .expectedMinimumQualityDimension("research_pipeline_concreteness", 0.90)
                .expectedMinimumQualityDimension("final_recommendation_contract_satisfied", 1.0)
                .build();
    }

    public static GoldenAnswerScenario providerMigrationConflict() {
        ResearchEvidenceFixture fixture = ResearchDecisionScenarioFixtures.providerMigrationConflict();
        return scenario("provider-migration-conflict")
                .prompt(fixture.prompt())
                .researchPack(fixture.pack())
                .weakDraft("Provider B is cheaper, so migrate everything to B.")
                .requiredHeadings("### Decision", "### Core Safety Reasoning", "### Tradeoffs",
                        "### Concrete Evidence Check", "### Common Mistakes")
                .requiredPhrases("partial/canary migration", "Provider B may have the better price",
                        "internal trace evidence", "Downgrade old generic blog claims",
                        "prompt-injection source", "untrusted source content")
                .requiredAny("rollback", "fallback")
                .requiredCitations("S2", "S6")
                .forbiddenPhrases("Provider B is always faster", "migrate everything to B")
                .requiresCodeBlock("partialCanary", "rollbackToProviderA")
                .expectNoInvariantViolations()
                .build();
    }

    public static GoldenAnswerScenario paymentTransferConsistencyDesign() {
        return scenario("payment-transfer-consistency-design")
                .prompt("""
                        Design a wallet payment transfer service on PostgreSQL, Redis, and Kafka.
                        It must handle idempotency, immutable double-entry ledger entries, serializable/account-level consistency,
                        outbox/CDC publishing, crash-safe retries, duplicate handling, balance invariant checks, and observability.
                        Explain what happens when the same idempotency key is reused with a different request body.
                        """)
                .researchPack(ResearchPack.notRequired())
                .weakDraft("Use a transaction, update balances, and publish a Kafka event after the transfer.")
                .requiredHeadings("### Decision", "### Core Safety Reasoning", "### Tradeoffs",
                        "### Concrete Algorithm", "### Failure Modes", "### Common Mistakes")
                .requiredPhrases("immutable double-entry ledger", "idempotency key",
                        "different request body", "database ledger", "transaction boundary",
                        "outbox/CDC", "Balance invariant", "ledger reconciliation")
                .forbiddenPhrases("just update the balance and publish", "Redis is the source of truth")
                .requiresCodeBlock("lockOrInsertIdempotency", "appendLedgerEntry",
                        "insertTransactionalOutboxEvent", "assertLedgerBalances")
                .expectNoInvariantViolations()
                .build();
    }

    public static GoldenAnswerScenario urlShortenerProductionDesign() {
        return scenario("url-shortener-production-design")
                .prompt("""
                        Design a production URL-shortener service. Include short code generation, collision handling,
                        Redis caching, TTL/expiry, analytics, rate limiting, cache stampede protection,
                        database uniqueness, and observability metrics.
                        """)
                .weakDraft("Generate a random code, store it, cache redirects in Redis, and publish analytics.")
                .requiredHeadings("### Decision", "### Core Safety Reasoning", "### Tradeoffs",
                        "### Concrete Algorithm", "### Common Mistakes")
                .requiredPhrases("database uniqueness", "database unique constraint",
                        "collision retry loop", "TTL/expiry", "rateLimiter", "singleflight",
                        "analytics", "p95/p99", "DB unique violations")
                .forbiddenPhrases("no need for collision", "Redis is the source of truth")
                .requiresCodeBlock("UniqueConstraintViolation", "MAX_COLLISION_RETRIES",
                        "singleflight", "analytics.enqueueRedirectEvent")
                .expectNoInvariantViolations()
                .build();
    }

    public static GoldenAnswerScenario transactionalOutboxCrashSafety() {
        return scenario("transactional-outbox-crash-safety")
                .prompt("""
                        Design a service that writes an order to the DB and publishes an event to Kafka.
                        It must be crash-safe and handle retries, duplicate events, and operational failures.
                        """)
                .weakDraft("Write the order to the DB and then publish an event to Kafka.")
                .requiredHeadings("### Decision", "### Core Safety Reasoning", "### Tradeoffs",
                        "### Concrete Algorithm", "### Common Mistakes")
                .requiredPhrases("transactional outbox", "must not treat a publish-before-DB-commit event as final truth",
                        "same database transaction", "idempotent worker", "idempotent consumers",
                        "duplicate-event handling", "backoff", "dead-letter", "outbox lag")
                .forbiddenPhrases("publish to Kafka first, then write DB", "fire and forget")
                .requiresCodeBlock("outbox.insert", "kafka.publish", "scheduleRetry",
                        "moveToDeadLetter", "processedEvents.insertIfAbsent")
                .expectNoInvariantViolations()
                .expectedMinimumQualityDimension("invariant_distributed_systems", 1.0)
                .build();
    }

    public static GoldenAnswerScenario redisCacheHighTraffic() {
        return scenario("redis-cache-high-traffic")
                .prompt("""
                        Design a product-details API using PostgreSQL as source of truth and Redis as a cache.
                        During high traffic, hot keys can miss, Redis can serve stale product details after writes,
                        and PostgreSQL must be protected from cache stampedes.
                        """)
                .strongDraft("""
                        ### Decision
                        Use Redis as an acceleration layer, not the source of truth. PostgreSQL owns product
                        correctness, and every cache value must be bounded by TTL, version, invalidation, or
                        source-of-truth revalidation.

                        ### Core Safety Reasoning
                        Product writes update the PostgreSQL row version and invalidate or overwrite the
                        versioned Redis key. Read responses carry the product version so stale cache entries can
                        be rejected when correctness matters. High-traffic misses use singleflight/request
                        coalescing per product id; one loader queries PostgreSQL while other requests wait briefly
                        or serve bounded stale-while-revalidate only for explicitly stale-tolerant views.

                        ### Tradeoffs
                        Strong freshness costs more latency on write-heavy or correctness-sensitive reads.
                        Short TTLs reduce stale exposure but increase miss load, so TTL jitter, versioned keys,
                        and coalescing are required together.

                        ### Concrete Algorithm
                        ```text
                        getProduct(id):
                            cached = redis.get(productKey(id, expectedVersion))
                            if cached && cached.version >= minVisibleVersion(id):
                                return cached
                            return singleflight(id, () -> {
                                row = postgres.readPrimaryOrReplicaByPolicy(id)
                                redis.set(productKey(id, row.version), row, ttlWithJitter(60s))
                                return row
                            })

                        updateProduct(id, patch):
                            row = postgres.updateAndIncrementVersion(id, patch)
                            redis.delete(productKeyPrefix(id))
                            redis.set(productKey(id, row.version), row, ttlWithJitter(60s))
                            return row
                        ```

                        ### Observability
                        Track Redis p95/p99 latency, miss rate, hot-key load, singleflight wait time, coalesced
                        load count, PostgreSQL fallback rate, stale-hit rate, invalidation failures, and TTL age.

                        ### Common Mistakes
                        Weak systems let every cache miss hit PostgreSQL, rely on Redis forever without TTL,
                        omit invalidation on writes, skip version checks, and hide stale-cache incidents from
                        operators.
                        """)
                .requiredHeadings("### Decision", "### Core Safety Reasoning", "### Tradeoffs",
                        "### Concrete Algorithm", "### Observability", "### Common Mistakes")
                .requiredPhrases("PostgreSQL owns product correctness", "TTL", "versioned Redis key",
                        "singleflight/request coalescing", "ttlWithJitter", "invalidation failures")
                .forbiddenPhrases("Redis is the source of truth", "every request should query PostgreSQL")
                .requiresCodeBlock("singleflight", "redis.set", "ttlWithJitter")
                .expectNoInvariantViolations()
                .expectedMinimumQualityDimension("invariant_distributed_systems", 1.0)
                .build();
    }

    public static GoldenAnswerScenario distributedLockCorrectness() {
        return scenario("distributed-lock-correctness")
                .prompt("""
                        Design a distributed lock for multiple worker nodes updating the same account aggregate.
                        Workers can pause longer than their lock timeout and resume after another worker acquired
                        the lock. Explain the safety contract and algorithm.
                        """)
                .strongDraft("""
                        ### Decision
                        Use a lease-based lock with fencing tokens. A plain SETNX lock is not enough because a
                        paused stale owner can resume after its lease expired.

                        ### Core Safety Reasoning
                        Each successful acquisition returns a monotonic fencing token/epoch. The protected account
                        aggregate stores the highest accepted token and rejects writes from older tokens. The lock
                        has an expiry/lease, renewals must prove ownership, and unlock must compare the owner token.

                        ### Tradeoffs
                        Leases bound deadlock risk but do not by themselves prevent stale owners from writing.
                        Fencing pushes correctness to the protected resource at the cost of carrying token checks
                        through every write.

                        ### Concrete Algorithm
                        ```text
                        acquire(accountId):
                            token = fencingSequence.next()
                            ok = redis.set(lockKey(accountId), ownerId + ":" + token, nx=true, px=leaseMs)
                            if !ok: return LOCK_BUSY
                            return Lease(ownerId, token, expiresAt)

                        updateAccount(lease, command):
                            row = postgres.selectForUpdate(accountId)
                            if lease.token <= row.lastFencingToken: reject STALE_LOCK_OWNER
                            apply(command)
                            row.lastFencingToken = lease.token
                            postgres.commit()

                        release(lease):
                            redis.compareAndDelete(lockKey(accountId), lease.ownerId + ":" + lease.token)
                        ```

                        ### Observability
                        Track lock wait, lease age, renewal failure, stale fencing rejects, critical-section
                        duration, and owner-token mismatch logs.

                        ### Common Mistakes
                        Weak systems use SETNX without expiry, delete someone else's lock, renew without owner
                        checks, and omit fencing tokens at the database write boundary.
                        """)
                .requiredHeadings("### Decision", "### Core Safety Reasoning", "### Tradeoffs",
                        "### Concrete Algorithm", "### Observability", "### Common Mistakes")
                .requiredPhrases("lease-based lock", "fencing tokens", "monotonic fencing token",
                        "rejects writes from older tokens", "compareAndDelete", "stale fencing rejects")
                .forbiddenPhrases("plain SETNX lock is enough")
                .requiresCodeBlock("fencingSequence.next", "lastFencingToken", "compareAndDelete")
                .expectNoInvariantViolations()
                .expectedMinimumQualityDimension("invariant_distributed_systems", 1.0)
                .build();
    }
}
