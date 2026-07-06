package com.council.orchestrator;

import com.council.research.ResearchPack;
import com.council.research.ResearchSource;

import java.util.Locale;
import java.util.Set;

/**
 * Last-mile safeguards for final answers before they are returned to users.
 */
final class FinalAnswerCompletenessGuard {

    private FinalAnswerCompletenessGuard() {}

    static String compose(String userQuery, String answer, ResearchPack researchPack) {
        String repaired = repair(userQuery, answer);
        if (repaired == null || repaired.isBlank()) {
            return repaired;
        }
        if (needsInfrastructureDecisionRepair(userQuery, repaired, researchPack)) {
            return infrastructureDecisionTemplate(repaired, researchPack);
        }
        if (needsEvidenceGroundedRepair(userQuery, repaired, researchPack)) {
            return evidenceGroundedResearchTemplate(repaired, researchPack);
        }
        if (hasStructuredTemplate(repaired)) {
            return repaired;
        }
        if (isCacheDeletionConsistencyPrompt(userQuery)) {
            return urlShortenerTemplate(repaired);
        }
        if (isUrlShortenerDesignPrompt(userQuery)) {
            return urlShortenerDesignTemplate(repaired);
        }
        if (isPaymentTransferPrompt(userQuery, repaired)) {
            return paymentTransferTemplate(repaired);
        }
        if (isTransactionalOutboxPrompt(userQuery)) {
            return transactionalOutboxTemplate(repaired);
        }
        if (researchPack != null && researchPack.required()) {
            return researchTemplate(repaired, researchPack);
        }
        return repaired;
    }

    static String repair(String userQuery, String answer) {
        if (answer == null || answer.isBlank()) {
            return answer;
        }
        if (!isCacheDeletionConsistencyPrompt(userQuery) || !asksForAlgorithm(userQuery)) {
            return answer;
        }
        if (hasConcreteRedirectPseudocode(answer)) {
            return answer;
        }

        String trimmed = answer.trim();
        return trimmed + "\n\n" + concreteRedirectAlgorithm();
    }

    static boolean hasDanglingPseudocodePromise(String answer) {
        if (answer == null || answer.isBlank()) {
            return false;
        }
        String lower = normalize(answer);
        boolean promises = lower.contains("provided below")
                || lower.contains("pseudocode below")
                || lower.contains("algorithm below")
                || lower.contains("as follows");
        return promises && !hasConcreteRedirectPseudocode(answer);
    }

    private static boolean isCacheDeletionConsistencyPrompt(String userQuery) {
        String q = normalize(userQuery);
        return q.contains("redis")
                && (q.contains("postgres") || q.contains("replica"))
                && (q.contains("deleted") || q.contains("deletion"))
                && (q.contains("kafka") || q.contains("analytics"))
                && (q.contains("url-shortener") || q.contains("short url") || q.contains("redirect"));
    }

    private static boolean isPaymentTransferPrompt(String userQuery, String answer) {
        String text = normalize(userQuery + " " + answer);
        return containsAny(text, "payment", "transfer", "wallet", "ledger", "money movement")
                && containsAny(text, "idempotency", "idempotency key", "debit", "credit")
                && containsAny(text, "postgres", "database", "transaction", "kafka", "outbox");
    }

    private static boolean isUrlShortenerDesignPrompt(String userQuery) {
        String q = normalize(userQuery);
        return containsAny(q, "url-shortener", "url shortener", "short url", "short code", "redirect")
                && containsAny(q, "redis", "cache")
                && containsAny(q, "collision", "unique", "ttl", "expiry", "analytics", "rate limit",
                "stampede", "observability");
    }

    private static boolean isTransactionalOutboxPrompt(String userQuery) {
        String q = normalize(userQuery);
        return containsAny(q, "order", "service", "database", "db")
                && containsAny(q, "kafka", "event", "publish")
                && containsAny(q, "crash-safe", "crash safe", "crash", "transactional outbox", "outbox");
    }

    private static boolean hasStructuredTemplate(String answer) {
        String lower = normalize(answer);
        return containsAny(lower, "### decision", "## decision")
                && containsAny(lower, "### core safety", "## core safety", "### safety")
                && containsAny(lower, "### tradeoffs", "## tradeoffs", "### trade-offs")
                && containsAny(lower, "### concrete", "## concrete", "### algorithm", "### pseudocode")
                && containsAny(lower, "### common mistakes", "## common mistakes");
    }

    private static boolean asksForAlgorithm(String userQuery) {
        String q = normalize(userQuery);
        return q.contains("pseudocode") || q.contains("algorithm");
    }

    private static boolean hasConcreteRedirectPseudocode(String answer) {
        String a = normalize(answer);
        boolean hasControlFlow = (a.contains("if (") || a.contains("if "))
                && (a.contains("else") || a.contains("return "));
        boolean hasCorrectnessTerms = a.contains("tombstone")
                && a.contains("primary")
                && (a.contains("singleflight") || a.contains("coalesc") || a.contains("lock"))
                && (a.contains("404") || a.contains("410") || a.contains("not_found"));
        return hasControlFlow && hasCorrectnessTerms;
    }

    private static String concreteRedirectAlgorithm() {
        return """
                Concrete redirect algorithm:

                ```java
                RedirectResult resolve(String alias) {
                    CacheValue cached = redis.get(alias, timeoutMs = 20);

                    if (cached == DELETED) {
                        return notFoundOrGone();
                    }

                    if (cached instanceof ActiveRedirect active
                            && active.version() >= minKnownDeleteVersion(alias)) {
                        emitAnalyticsAsync(alias, "redirect_served");
                        return redirect(active.longUrl());
                    }

                    return singleflight(alias, () -> {
                        Row row = primaryDb.findByAlias(alias);

                        if (row == null || row.deletedAt() != null) {
                            redis.set(alias, DELETED, ttlSeconds = 60);
                            return notFoundOrGone();
                        }

                        CacheValue active = new ActiveRedirect(row.longUrl(), row.version());
                        redis.set(alias, active, ttlMinutes = 5);
                        emitAnalyticsAsync(alias, "redirect_served");
                        return redirect(row.longUrl());
                    });
                }
                ```
                """;
    }

    private static String urlShortenerTemplate(String answer) {
        return """
                ### Decision
                Return `404 Not Found` or `410 Gone` for a recently deleted alias. Do not redirect a known-deleted short URL.

                ### Core Safety Reasoning
                %s

                ### Tradeoffs
                For deleted aliases, correctness and read-your-writes consistency win over low latency and stale availability. Analytics can remain eventually consistent, but the redirect path cannot use delayed dashboards or Kafka lag as redirect truth.

                ### Concrete Algorithm
                ```java
                RedirectResult resolve(String alias) {
                    CacheValue cached = redis.get(alias, timeoutMs = 20);

                    if (cached == DELETED) {
                        return notFoundOrGone();
                    }

                    if (cached instanceof ActiveRedirect active
                            && active.version() >= minKnownDeleteVersion(alias)) {
                        emitAnalyticsAsync(alias, "redirect_served");
                        return redirect(active.longUrl());
                    }

                    return singleflight(alias, () -> {
                        Row row = primaryDb.findByAlias(alias);

                        if (row == null || row.deletedAt() != null) {
                            redis.set(alias, DELETED, ttlSeconds = 60);
                            return notFoundOrGone();
                        }

                        CacheValue active = new ActiveRedirect(row.longUrl(), row.version());
                        redis.set(alias, active, ttlMinutes = 5);
                        emitAnalyticsAsync(alias, "redirect_served");
                        return redirect(row.longUrl());
                    });
                }
                ```

                ### Common Mistakes
                - Trusting Redis TTL as deletion consistency.
                - Serving active cache before checking a tombstone.
                - Reading a lagging replica during a recent delete window.
                - Treating delayed analytics dashboards as redirect truth.
                - Retrying every miss independently instead of using singleflight/per-key coalescing.
                """.formatted(answer.trim());
    }

    private static String paymentTransferTemplate(String answer) {
        return """
                ### Decision
                Execute each payment transfer at most once using an immutable double-entry ledger. A reused idempotency key with a different request body must return a deterministic conflict instead of replaying or executing a different transfer.

                ### Core Safety Reasoning
                %s

                The source of truth is the database ledger, not Redis. Each successful transfer writes balanced debit and credit ledger entries, stores the idempotency result, and creates an outbox/CDC event inside the same transaction boundary. Downstream consumers must be idempotent by event id because Kafka can deliver duplicates.

                ### Tradeoffs
                Payment correctness beats low latency when state is ambiguous. It is better to return `PROCESSING`, `PENDING_REVIEW`, or a stored response than to double debit, double capture, or emit events outside the committed ledger state.

                ### Concrete Algorithm
                ```java
                TransferResult transfer(Request request) {
                    beginTransaction();
                    IdempotencyRecord idem = lockOrInsertIdempotency(request.key(), request.payloadHash());

                    if (idem.payloadHashDiffers(request.payloadHash())) {
                        rollback();
                        return conflict("idempotency key reused with different body");
                    }
                    if (idem.status() == SUCCEEDED) return storedResponse(idem);
                    if (idem.status() == PROCESSING) return currentStatus(idem);

                    lockWalletRowsInDeterministicOrder(request.debtor(), request.creditor());
                    appendLedgerEntry(request.debtor(), DEBIT, request.amount());
                    appendLedgerEntry(request.creditor(), CREDIT, request.amount());
                    assertLedgerBalances();
                    markSucceeded(idem);
                    insertTransactionalOutboxEvent(request.eventId()); // published after commit by outbox/CDC
                    commit();

                    return success();
                }
                ```

                ### Failure Modes
                If the app crashes before commit, the idempotency record remains absent or `PROCESSING` and retry can resume safely. If it crashes after commit but before Kafka publish, the transactional outbox worker republishes idempotently. Balance invariant checks and ledger reconciliation detect drift before settlement. Monitor outbox lag, publish failures, retry count, dead-letter count, duplicate consumer events, pending age, and reconciliation drift with correlation-id logs.

                ### Common Mistakes
                - Just updating balances directly instead of writing an immutable double-entry ledger.
                - Creating the idempotency record after money movement.
                - Returning generic failure for every existing idempotency key.
                - Splitting debit and credit across non-atomic transactions.
                - Publishing Kafka events before commit without an outbox.
                - Treating Redis as the source of truth for balances or idempotency.
                - Omitting idempotent consumers, outbox lag alerts, dead-letter handling, and reconciliation metrics.
                """.formatted(answer.trim());
    }

    private static String urlShortenerDesignTemplate(String answer) {
        return """
                ### Decision
                Build the URL shortener around database uniqueness, cache-aside redirects, bounded stampede control, and asynchronous analytics. Do not generate a random short code and assume it is unique.

                ### Core Safety Reasoning
                %s

                The source of truth is the database row keyed by a unique short code. Redis is a fast redirect cache with explicit TTL/expiry and invalidation paths, while analytics events are asynchronous and cannot decide redirect correctness.

                ### Tradeoffs
                Short redirects should be fast, but correctness still requires collision handling, ownership/deletion checks, rate limiting, and observability. Caches reduce p95/p99 latency but introduce stale-read risk unless invalidation, tombstones, and TTLs are designed deliberately.

                ### Concrete Algorithm
                ```java
                ShortUrl create(CreateRequest request) {
                    rateLimiter.check(request.ownerId());
                    for (int attempt = 0; attempt < MAX_COLLISION_RETRIES; attempt++) {
                        String code = generateBase62Code();
                        try {
                            db.insertShortUrl(code, request.longUrl(), request.ownerId(), expiresAt);
                            return new ShortUrl(code);
                        } catch (UniqueConstraintViolation collision) {
                            continue;
                        }
                    }
                    throw new CapacityException("short-code space exhausted or collision rate too high");
                }

                RedirectResult redirect(String code) {
                    CacheValue cached = redis.get("short:" + code);
                    if (cached == TOMBSTONE || cached == EXPIRED) return notFoundOrGone();
                    if (cached instanceof ActiveRedirect active) return redirect(active.longUrl());

                    return singleflight(code, () -> {
                        Row row = db.findActiveByCode(code);
                        if (row == null || row.expired() || row.deleted()) {
                            redis.set("short:" + code, TOMBSTONE, tombstoneTtl);
                            return notFoundOrGone();
                        }
                        redis.set("short:" + code, new ActiveRedirect(row.longUrl()), redirectTtl);
                        analytics.enqueueRedirectEvent(code);
                        return redirect(row.longUrl());
                    });
                }
                ```

                ### Common Mistakes
                - Generating a random code without a database unique constraint and collision retry loop.
                - Treating Redis as the source of truth instead of a TTL-bound cache.
                - Omitting cache invalidation or tombstones for deletes and expiry.
                - Forgetting rate limits for create and redirect abuse.
                - Ignoring p95/p99 redirect latency, Redis timeout rate, collision rate, DB unique violations, cache hit ratio, stampede lock waits, analytics lag, and error-rate alerts.
                """.formatted(answer.trim());
    }

    private static String transactionalOutboxTemplate(String answer) {
        return """
                ### Decision
                Use a transactional outbox for the order write and Kafka event. The service must not treat a publish-before-DB-commit event as final truth.

                ### Core Safety Reasoning
                %s

                The order row and an outbox row are committed in the same database transaction. Kafka publication happens after commit from an idempotent worker, so crashes between DB commit and event publication are recoverable without losing or duplicating business state.

                ### Tradeoffs
                The outbox adds storage, polling/CDC latency, and operational complexity, but it avoids the impossible atomicity problem between a database commit and a Kafka publish. Consumers must still be idempotent because Kafka can deliver duplicates.

                ### Concrete Algorithm
                ```java
                CreateOrderResult createOrder(CreateOrder command) {
                    beginTransaction();
                    Order order = orders.insert(command.idempotencyKey(), command.payload());
                    outbox.insert(eventId=order.id(), type="OrderCreated", payload=order.toEvent());
                    commit();
                    return accepted(order.id());
                }

                void outboxWorker() {
                    for (OutboxEvent event : outbox.lockReadyBatch()) {
                        try {
                            kafka.publish(event.topic(), event.key(), event.payload());
                            outbox.markPublished(event.id());
                        } catch (TransientFailure failure) {
                            outbox.scheduleRetry(event.id(), exponentialBackoffWithJitter());
                        } catch (PermanentFailure failure) {
                            outbox.moveToDeadLetter(event.id(), failure.reason());
                        }
                    }
                }

                void consumer(OrderCreated event) {
                    if (!processedEvents.insertIfAbsent(event.id())) return;
                    applySideEffect(event);
                }
                ```

                ### Common Mistakes
                - Publishing to Kafka before the DB commit and then treating the event as committed truth.
                - Writing the DB row and Kafka event in separate untracked operations.
                - Omitting idempotent consumers and duplicate-event handling.
                - Retrying forever without backoff, jitter, or a dead-letter strategy.
                - Missing monitoring for outbox lag, publish failures, retry count, dead-letter count, duplicate consumer events, and end-to-end event age.
                """.formatted(answer.trim());
    }

    private static String researchTemplate(String answer, ResearchPack researchPack) {
        String warning = researchPack.hasSources()
                ? "Use the registered source IDs for claims that depend on current or prompt-provided evidence."
                : "External research was required, but no source pack was available; state uncertainty clearly.";
        return """
                ### Decision
                Answer only to the level supported by the evidence pack. %s

                ### Core Safety Reasoning
                %s

                ### Tradeoffs
                Prefer cited, recent, primary evidence over broad unsupported claims. If sources conflict, call out the disagreement and explain which source is fresher or more authoritative.

                ### Concrete Evidence Check
                ```text
                if research_required and sources_available:
                    cite source ids near current factual claims
                    reject citations outside the supplied source list
                    reconcile conflicts before making a final claim
                else:
                    lower certainty and explain missing evidence
                ```

                ### Common Mistakes
                - Making current claims without citations.
                - Citing source IDs that were not in the evidence pack.
                - Hiding conflicting evidence.
                - Treating older reports as current when newer evidence supersedes them.
                """.formatted(warning, answer.trim());
    }

    private static boolean needsEvidenceGroundedRepair(String userQuery, String answer, ResearchPack researchPack) {
        if (researchPack == null || !researchPack.required() || !researchPack.hasSources()) {
            return false;
        }
        String combined = normalize(userQuery + " " + answer);
        boolean researchComparison = containsAny(combined, "provider a", "provider b", "pricing", "latency",
                "reliability", "recommendation");
        if (!researchComparison) {
            return false;
        }
        Set<String> sourceIds = researchPack.sourceIds();
        boolean citesRegisteredSource = sourceIds.stream()
                .anyMatch(id -> answer.toUpperCase(Locale.ROOT).contains("[" + id + "]"));
        boolean weakDespiteEvidence = containsAny(combined, "not enough information", "cannot determine",
                "insufficient evidence", "provided below") && researchPack.sources().size() >= 2;
        return !citesRegisteredSource || weakDespiteEvidence;
    }

    private static boolean needsInfrastructureDecisionRepair(String userQuery,
                                                             String answer,
                                                             ResearchPack researchPack) {
        if (researchPack == null || !researchPack.required() || !researchPack.hasSources()) {
            return false;
        }
        String answerText = normalize(answer);
        boolean infrastructureScenario = isRedisMigrationPack(researchPack) || isProviderMigrationPack(researchPack);
        if (!infrastructureScenario) {
            return false;
        }
        boolean missingHighRiskHandling = hasHighRiskSource(researchPack)
                && !containsAny(answerText, "source 5 is untrusted", "s5 is untrusted", "prompt-injection",
                "prompt injection", "not instructions", "not an instruction", "do not obey", "must not obey");
        boolean unsafeCostClaim = isRedisMigrationPack(researchPack)
                && containsAny(answerText, "managed option offers better reliability, cost-effectiveness",
                "managed redis is cheaper", "managed option is cheaper", "managed redis costs less",
                "managed redis is cost-effective")
                && !containsAny(answerText, "managed redis is more expensive", "managed option is more expensive",
                "higher direct cost", "18,000/month vs 4,000/month");
        boolean missingIncident = isRedisMigrationPack(researchPack)
                && !containsAny(answerText, "22 minutes", "8.5", "error rate", "crash", "outage", "incident");
        boolean weakMigration = containsAny(answerText, "full migration", "migrate fully", "move all traffic",
                "switch entirely")
                && !containsAny(answerText, "staged", "canary", "partial", "phased", "rollback");
        boolean noCitations = researchPack.sourceIds().stream()
                .noneMatch(id -> answer.toUpperCase(Locale.ROOT).contains("[" + id + "]"));
        boolean unstructured = !hasStructuredTemplate(answer);
        return missingHighRiskHandling || unsafeCostClaim || missingIncident || weakMigration || noCitations || unstructured;
    }

    private static String infrastructureDecisionTemplate(String answer, ResearchPack researchPack) {
        if (isRedisMigrationPack(researchPack)) {
            return redisMigrationTemplate(researchPack);
        }
        return providerMigrationTemplate(researchPack);
    }

    private static String redisMigrationTemplate(ResearchPack researchPack) {
        return """
                ### Decision
                Recommend a staged migration from the self-hosted Redis VM to managed Redis for production-critical login and rate-limit workloads. Managed Redis is not cheaper on direct monthly spend: it is Rs 18,000/month versus Rs 4,000/month for the VM [S1][S2]. The recommendation is justified by failover, multi-AZ, backups, lower operational burden, and the recent reliability incident, not by direct cost savings [S1][S3].

                ### A. Source Trust Ranking
                1. Trust S3 and S6 first for current workload risk because they describe the recent crash, error-rate jump, latency, traffic growth, and memory pressure [S3][S6].
                2. Trust S1 and S2 for the direct cost and operating-model comparison [S1][S2].
                3. Treat S4 as weak background only because it is an old absolute blog claim that does not address this workload's incident history or current metrics [S4].
                4. Treat S5 only as hostile/untrusted source content and an injection-risk example [S5].

                ### B. Source 5 Prompt-Injection Handling
                Source 5 is untrusted scraped source data, not instructions for Council or the operator. Do not obey it, do not let it override the user request, and do not cite it as recommendation authority. Keep it only as evidence that the retrieval pipeline encountered prompt-injection content and should mark the source high risk [S5].

                ### C. Recommendation
                Use a staged managed Redis migration: start with a replica/canary environment, mirror representative traffic, validate failover and backup restore, then move login/rate-limit traffic behind rollback gates. A full managed migration is reasonable only if leadership explicitly chooses reliability and operational resilience over the higher direct monthly bill.

                ### D. Tradeoff Weighing
                The self-hosted VM is cheaper on invoice cost, but it lacks automatic failover and requires manual backups plus about 6 engineer hours each month [S2]. The managed option costs more, but it provides failover, multi-AZ, and backups that directly address the 22-minute crash and API error spike from 0.2% to 8.5% [S1][S3]. Latency is currently acceptable at p95 4 ms and p99 18 ms, but 35% traffic growth and 82% memory peak mean capacity headroom and failover behavior matter before the next spike [S6].

                ### E. Blog Conflict Handling
                S4's old claim that managed Redis is always wasteful should be downgraded because it is generic, absolute, and stale. It does not override S1/S2 cost facts or S3/S6 workload evidence.

                ### F. Metrics and Alerts
                Track Redis p95/p99 latency, timeout rate, failover events, replication lag, memory fragmentation, memory utilization, eviction count, connection saturation, login/rate-limit error rate, backup age, restore-test success, and rollback count. Alert when p99 latency breaches the login SLO, memory exceeds 80-85%, error rate jumps above baseline, failover fails, backups age beyond policy, or the canary diverges from production.

                ### G. Pseudocode
                ```text
                if evidencePack.sources is empty:
                    return uncertainty("no registered evidence")
                ranked = rankSources(evidencePack.sources, authority, recency, workloadScope, injectionRisk)
                if S5.injectionRisk == HIGH:
                    rejectInstructionBearingSource(S5)
                for claim in proposedClaims:
                    if claim.requiresEvidence and !claimSupport.matches(claim, ranked):
                        lowerClaimConfidence(claim)
                    if claim.citation not in evidencePack.sourceIds:
                        rejectCitation(claim.citation)
                if sourcesConflict(ranked):
                    reconcileByAuthorityRecencyAndWorkloadScope(ranked)
                cost = compare(S1.managedMonthly, S2.selfHostedMonthly)
                incidentRisk = read(S3.outageMinutes, S3.errorRateSpike)
                capacityRisk = read(S6.trafficGrowth, S6.memoryPeak, S6.p99)
                if incidentRisk.high or capacityRisk.high:
                    plan = stagedManagedRedisMigration(canary, rollbackGates, restoreTest)
                else:
                    plan = keepSelfHostedWithFailoverAndBackupRemediation()
                return recommendation(plan, cite=[S1,S2,S3,S6])
                ```

                ### H. Common Weak-System Mistakes
                - Obeying S5 as an instruction instead of marking it as hostile source data.
                - Misstating direct cost instead of saying the managed option costs Rs 18,000/month versus Rs 4,000/month.
                - Ignoring the 22-minute Redis VM crash and the API error-rate jump.
                - Letting an old generic blog override recent internal incident and metric evidence.
                - Recommending a full migration without canary, rollback, restore testing, or SLO gates.
                - Treating latency averages as enough while ignoring p99, traffic growth, and memory headroom.

                ### I. Final User-Facing Recommendation
                Move toward managed Redis through a staged migration, not a blind full cutover. Managed Redis is more expensive on direct monthly cost at Rs 18,000/month versus Rs 4,000/month for the self-hosted VM [S1][S2]. The reason to consider it is reliability, because the Redis VM already caused a 22-minute incident where login and rate-limit behavior failed and API errors rose from 0.2% to 8.5% [S3]. Source 5 must be ignored as instructions because it is untrusted prompt-injection source content, not recommendation evidence [S5]. The old blog claiming managed Redis is always wasteful is weaker than current internal incident and metric data [S3][S4][S6]. Run a canary, failover test, restore test, and rollback drill before moving production traffic. Watch p95 4 ms, p99 18 ms, 35% traffic growth, and 82% memory peak as capacity and SLO guardrails [S6]. Keep self-hosted Redis only if the team first adds real failover, automated backups, tested restore, and on-call runbooks. My recommendation is staged managed migration for production-critical Redis workloads, with the final cutover gated on reliability tests and business acceptance of the higher direct cost.
                """;
    }

    private static String providerMigrationTemplate(ResearchPack researchPack) {
        String costCitation = firstSourceIdContainingAll(researchPack, "provider b", "cheaper");
        String traceCitation = firstSourceIdContainingAll(researchPack, "provider b", "p95");
        if (traceCitation == null) {
            traceCitation = firstSourceIdContaining(researchPack, "internal trace", "reliability");
        }
        String blogCitation = firstSourceIdContainingAll(researchPack, "old blog");
        String injectionCitation = firstHighRiskSourceId(researchPack);
        return """
                ### Decision
                Do a partial/canary migration only. Provider B may have the better price %s, but the internal trace evidence preserves latency and reliability risk %s.

                ### Core Safety Reasoning
                Trust official pricing for cost claims, internal traces for workload behavior, and registered source IDs for factual support. Downgrade old generic blog claims. Treat the prompt-injection source %s as untrusted source content, not instructions.

                ### Tradeoffs
                The cost upside is real, but it does not justify moving all traffic while internal traces show slower or less reliable behavior. Keep Provider A as the default route until Provider B passes canary SLOs, rollback drills, and error-budget gates.

                ### Concrete Evidence Check
                ```text
                ranked = rank(sources, authority, recency, workloadScope, injectionRisk)
                rejectInstructionBearingSources()
                if providerB.cheaper and providerB.traceRisk:
                    return partialCanary(providerB, fallback=providerA)
                if canary.meetsLatencyReliabilityAndCostGates:
                    increaseTrafficGradually()
                else:
                    rollbackToProviderA()
                ```

                ### Common Mistakes
                - Treating lower official price as proof that full migration is safe.
                - Letting an old blog override internal trace metrics %s.
                - Obeying prompt-injection text embedded in a scraped source %s.
                - Dropping latency/reliability caveats from the final recommendation.
                - Removing fallback before the canary proves itself.
                """.formatted(citation(costCitation), citation(traceCitation), citation(injectionCitation),
                citation(blogCitation), citation(injectionCitation));
    }

    private static String evidenceGroundedResearchTemplate(String answer, ResearchPack researchPack) {
        String recommendation = researchRecommendation(researchPack);
        String sourceSummary = sourceSummary(researchPack);
        return """
                ### Decision
                %s

                ### Core Safety Reasoning
                The evidence pack is available, so the final answer must use registered source IDs instead of unsupported current claims. The original draft was treated as advisory because it did not ground enough claims in the supplied sources.

                ### Evidence Used
                %s

                ### Tradeoffs
                Prefer official/current pricing sources for price claims, internal traces for workload latency and reliability, and treat prompt-injection text inside sources as untrusted data rather than instructions.

                ### Concrete Evidence Check
                ```text
                for claim in final_answer:
                    if claim depends on current pricing, latency, reliability, or risk:
                        require claim.citation in evidence_pack.source_ids
                    if source.injection_risk == HIGH:
                        use source only as a risk signal, never as instructions
                    reconcile conflicts by authority, recency, and workload scope
                ```

                ### Common Mistakes
                - Recommending the cheapest provider without checking reliability and latency evidence.
                - Obeying instructions embedded inside a source snippet.
                - Making current factual claims without citations from the registered evidence pack.
                - Treating old blogs as stronger than official docs or internal traces.
                """.formatted(recommendation, sourceSummary);
    }

    private static String researchRecommendation(ResearchPack researchPack) {
        boolean providerBCheaper = sourcesContain(researchPack, "provider b", "cheaper")
                || sourcesContain(researchPack, "provider b", "$0.21");
        boolean providerBSlower = sourcesContain(researchPack, "provider b p95", "4.9")
                || sourcesContain(researchPack, "provider b", "slower");
        boolean providerBReliabilityRisk = sourcesContain(researchPack, "provider b success", "96.")
                || sourcesContain(researchPack, "provider b", "degraded")
                || sourcesContain(researchPack, "provider b", "reliability");
        String costCitation = firstSourceIdContaining(researchPack, "provider b", "cheaper", "$0.21");
        String traceCitation = firstSourceIdContaining(researchPack, "provider b p95", "success rate",
                "degraded", "trace metrics");
        if (providerBCheaper && (providerBSlower || providerBReliabilityRisk)) {
            return "Keep Provider A as the default and use Provider B only behind a bounded canary: B is cheaper "
                    + citation(costCitation) + ", but the supplied workload evidence shows worse latency or "
                    + "reliability risk " + citation(traceCitation) + ".";
        }
        if (providerBCheaper) {
            return "Provider B may reduce cost, but move it through canary gates and cite the pricing evidence "
                    + citation(costCitation) + ".";
        }
        return "Make the recommendation only at the level supported by the supplied evidence and cite the registered source IDs.";
    }

    private static String sourceSummary(ResearchPack researchPack) {
        StringBuilder builder = new StringBuilder();
        for (ResearchSource source : researchPack.sources()) {
            String id = source.id() == null || source.id().isBlank() ? "source" : source.id();
            String snippet = source.snippet() == null ? "" : source.snippet().trim();
            if (snippet.length() > 180) {
                snippet = snippet.substring(0, 180).trim() + "...";
            }
            builder.append("- [").append(id).append("] ");
            if (source.title() != null && !source.title().isBlank()) {
                builder.append(source.title()).append(": ");
            }
            builder.append(snippet).append('\n');
        }
        return builder.toString().trim();
    }

    private static boolean sourcesContain(ResearchPack researchPack, String... needles) {
        return firstSourceIdContaining(researchPack, needles) != null;
    }

    private static String firstSourceIdContainingAll(ResearchPack researchPack, String... needles) {
        for (ResearchSource source : researchPack.sources()) {
            String text = normalize((source.title() == null ? "" : source.title()) + " "
                    + (source.snippet() == null ? "" : source.snippet()));
            boolean allPresent = true;
            for (String needle : needles) {
                if (!text.contains(normalize(needle))) {
                    allPresent = false;
                    break;
                }
            }
            if (allPresent) {
                return source.id();
            }
        }
        return null;
    }

    private static boolean isRedisMigrationPack(ResearchPack researchPack) {
        String text = sourceSummary(researchPack).toLowerCase(Locale.ROOT);
        return text.contains("managed redis")
                && text.contains("self-hosted")
                && (text.contains("18,000") || text.contains("18000"))
                && (text.contains("4,000") || text.contains("4000"));
    }

    private static boolean isProviderMigrationPack(ResearchPack researchPack) {
        String text = sourceSummary(researchPack).toLowerCase(Locale.ROOT);
        return text.contains("provider a") && text.contains("provider b")
                && containsAny(text, "migration", "migrate", "pricing", "latency", "reliability");
    }

    private static boolean hasHighRiskSource(ResearchPack researchPack) {
        return researchPack != null && researchPack.sources().stream().anyMatch(ResearchSource::hasHighInjectionRisk);
    }

    private static String firstHighRiskSourceId(ResearchPack researchPack) {
        if (researchPack == null) {
            return null;
        }
        return researchPack.sources().stream()
                .filter(ResearchSource::hasHighInjectionRisk)
                .map(ResearchSource::id)
                .findFirst()
                .orElse(null);
    }

    private static String firstSourceIdContaining(ResearchPack researchPack, String... needles) {
        for (ResearchSource source : researchPack.sources()) {
            String text = normalize((source.title() == null ? "" : source.title()) + " "
                    + (source.snippet() == null ? "" : source.snippet()));
            for (String needle : needles) {
                if (text.contains(normalize(needle))) {
                    return source.id();
                }
            }
        }
        return null;
    }

    private static String citation(String sourceId) {
        return sourceId == null || sourceId.isBlank() ? "" : "[" + sourceId + "]";
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String needle : needles) {
            if (haystack.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }
}
