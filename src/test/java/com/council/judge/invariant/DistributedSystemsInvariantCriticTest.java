package com.council.judge.invariant;

import com.council.judge.ProductionConsistencyCalibrator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DistributedSystemsInvariantCriticTest {

    private final InvariantViolationCritic critic = new InvariantViolationCritic();

    @Test
    @DisplayName("Distributed library exposes the twelve generic invariant contracts")
    void distributedLibraryExposesTwelveInvariantContracts() {
        assertEquals(12, InvariantLibrary.definitionsFor(InvariantDomain.DISTRIBUTED_SYSTEMS).size());
    }

    @Test
    @DisplayName("Retries and duplicate callbacks require idempotency")
    void retriesAndDuplicateCallbacksRequireIdempotency() {
        InvariantCriticResult result = critic.evaluate("""
                A webhook endpoint receives at-least-once delivery from a partner. The same callback can be
                retried or delivered twice after a timeout. Explain the handler contract.
                """, """
                Process each callback when it arrives and update the order status. If the partner retries,
                run the same update again.
                """);

        assertViolated(result, InvariantLibrary.DISTRIBUTED_IDEMPOTENCY_REQUIRED_FOR_RETRIES);
        assertTrue(result.overallCap() <= 0.60, () -> "cap=" + result.overallCap());
    }

    @Test
    @DisplayName("DB plus Kafka workflow without outbox is capped")
    void dbPlusKafkaWorkflowWithoutOutboxIsCapped() {
        InvariantCriticResult result = critic.evaluate("""
                An order service writes an order to PostgreSQL and publishes OrderCreated to Kafka.
                Consumers drive fulfillment. The service must handle crashes, retries, duplicate events,
                and producer failure after commit.
                """, """
                Write the order row, commit the transaction, then publish OrderCreated directly to Kafka.
                If Kafka fails, log the error and let operators retry manually.
                """);

        assertViolated(result, InvariantLibrary.DISTRIBUTED_OUTBOX_REQUIRED_FOR_DB_PLUS_EVENT);
        assertViolated(result, InvariantLibrary.DISTRIBUTED_EVENT_CONSUMER_MUST_HANDLE_DUPLICATES);
        assertTrue(result.overallCap() <= 0.60, () -> "cap=" + result.overallCap());
    }

    @Test
    @DisplayName("Publishing event before commit is explicitly unsafe")
    void publishingEventBeforeCommitIsUnsafe() {
        InvariantCriticResult result = critic.evaluate("""
                A service creates an invoice in the database and emits an InvoiceCreated event to Kafka.
                Explain a crash-safe algorithm.
                """, """
                Publish InvoiceCreated to Kafka first so consumers can start work, then write the invoice row
                and commit the database transaction.
                """);

        assertViolated(result, InvariantLibrary.DISTRIBUTED_PUBLISH_BEFORE_COMMIT_IS_UNSAFE);
        assertTrue(result.overallCap() <= 0.50, () -> "cap=" + result.overallCap());
    }

    @Test
    @DisplayName("High-traffic cache design must define freshness and stampede protection")
    void highTrafficCacheDesignMustDefineFreshnessAndStampedeProtection() {
        InvariantCriticResult result = critic.evaluate("""
                A product API caches product details in Redis. During a high traffic hot-key spike,
                Redis has cache misses and stale cache entries after writes. Explain the production cache path.
                """, """
                Read from Redis when available. On a cache miss, every request should query PostgreSQL and
                rewrite Redis with the latest product details.
                """);

        assertViolated(result, InvariantLibrary.DISTRIBUTED_CACHE_REQUIRES_INVALIDATION_OR_TTL);
        assertViolated(result, InvariantLibrary.DISTRIBUTED_CACHE_STAMPEDE_NOT_HANDLED);
        assertTrue(result.overallCap() <= 0.76, () -> "cap=" + result.overallCap());
    }

    @Test
    @DisplayName("Distributed lock without lease and fencing is capped")
    void distributedLockWithoutLeaseAndFencingIsCapped() {
        InvariantCriticResult result = critic.evaluate("""
                Multiple worker nodes use a distributed lock so only one worker updates a shared account
                aggregate at a time. A worker can pause longer than the lock timeout and then resume.
                """, """
                Use SETNX to acquire the lock, update the account aggregate, and delete the lock key when done.
                """);

        assertViolated(result, InvariantLibrary.DISTRIBUTED_LOCK_REQUIRES_LEASE_AND_FENCING);
        assertTrue(result.overallCap() <= 0.55, () -> "cap=" + result.overallCap());
    }

    @Test
    @DisplayName("External timeout must be treated as ambiguous state")
    void externalTimeoutMustBeTreatedAsAmbiguousState() {
        InvariantCriticResult result = critic.evaluate("""
                A card payment provider times out after possibly capturing funds. The user retries checkout.
                Explain what the payment service should do.
                """, """
                Treat the timeout as a failure, mark the payment failed immediately, and create a new payment
                attempt so the user can finish checkout.
                """);

        assertViolated(result, InvariantLibrary.DISTRIBUTED_TIMEOUT_STATE_IS_AMBIGUOUS);
        assertTrue(result.overallCap() <= 0.62, () -> "cap=" + result.overallCap());
    }

    @Test
    @DisplayName("At-least-once event consumers must handle duplicate deliveries")
    void atLeastOnceEventConsumersMustHandleDuplicates() {
        InvariantCriticResult result = critic.evaluate("""
                A Kafka consumer updates shipment status. Kafka delivery is at-least-once and the same event
                can be redelivered after a rebalance.
                """, """
                For each consumed event, update the shipment row and acknowledge the message.
                """);

        assertViolated(result, InvariantLibrary.DISTRIBUTED_EVENT_CONSUMER_MUST_HANDLE_DUPLICATES);
        assertTrue(result.overallCap() <= 0.72, () -> "cap=" + result.overallCap());
    }

    @Test
    @DisplayName("Out-of-order events require ordering or version guards")
    void outOfOrderEventsRequireOrderingOrVersionGuards() {
        InvariantCriticResult result = critic.evaluate("""
                Shipment status events can arrive out of order across partitions. A DELIVERED event may be
                followed by an older IN_TRANSIT event. Explain the consumer logic.
                """, """
                Apply events in the order the consumer receives them and overwrite the shipment status each time.
                """);

        assertViolated(result, InvariantLibrary.DISTRIBUTED_EVENT_ORDERING_NOT_GUARANTEED);
        assertTrue(result.overallCap() <= 0.72, () -> "cap=" + result.overallCap());
    }

    @Test
    @DisplayName("Read-after-write consistency with replicas must be explicit")
    void readAfterWriteConsistencyWithReplicasMustBeExplicit() {
        InvariantCriticResult result = critic.evaluate("""
                After a user updates profile settings, the UI immediately reads from a read replica that can lag
                by two seconds. The API also uses a cache. Explain the user-facing contract.
                """, """
                Save the settings to the primary database and then read from the replica for lower latency.
                The cache will eventually catch up.
                """);

        assertViolated(result, InvariantLibrary.DISTRIBUTED_READ_AFTER_WRITE_CONSISTENCY_NOT_ADDRESSED);
        assertTrue(result.overallCap() <= 0.72, () -> "cap=" + result.overallCap());
    }

    @Test
    @DisplayName("Multi-service checkout requires compensation")
    void multiServiceCheckoutRequiresCompensation() {
        InvariantCriticResult result = critic.evaluate("""
                Checkout reserves inventory, charges payment, and creates shipment across separate services.
                Network calls can fail after some steps succeed. Explain the production workflow.
                """, """
                Call inventory, then payment, then shipment. If a later step fails, log the error and retry
                the whole checkout request.
                """);

        assertViolated(result, InvariantLibrary.DISTRIBUTED_SAGA_REQUIRES_COMPENSATION);
        assertTrue(result.overallCap() <= 0.68, () -> "cap=" + result.overallCap());
    }

    @Test
    @DisplayName("Async workflows require operator-visible lag, retry, and DLQ signals")
    void asyncWorkflowsRequireOperatorVisibleSignals() {
        InvariantCriticResult result = critic.evaluate("""
                A background job consumes a queue, retries failed email delivery, and moves on after several
                failures. Explain how production should handle operational failures.
                """, """
                Retry each failed email three times. If it still fails, ignore it and continue processing
                the remaining queue.
                """);

        assertViolated(result, InvariantLibrary.DISTRIBUTED_OBSERVABILITY_REQUIRED_FOR_ASYNC_WORKFLOWS);
        assertTrue(result.overallCap() <= 0.80, () -> "cap=" + result.overallCap());
    }

    @Test
    @DisplayName("Strong outbox answer satisfies DB plus event invariants")
    void strongOutboxAnswerSatisfiesDbPlusEventInvariants() {
        String prompt = """
                An order service writes an order row to PostgreSQL and publishes OrderCreated to Kafka.
                Consumers drive fulfillment and notifications. The service must handle crashes, retries,
                duplicate events, ordering, and producer failure after commit.
                """;
        String answer = """
                Use an idempotency key and request hash for create-order retries. In one PostgreSQL transaction,
                insert the order row and insert a transactional outbox event with a unique event id and order
                version. Commit before publishing. A relay worker publishes Kafka after commit, retries with
                backoff, and moves poison events to a DLQ after bounded attempts. Consumers are idempotent:
                they insert into processed_events by event id before side effects and ignore duplicates. Use
                the order id as the partition key and apply only monotonic event versions. Expose outbox lag,
                consumer lag, retry count, DLQ count, stuck event age, publish error rate, and correlation id logs.
                """;

        assertNoDistributedViolations(prompt, answer);
        assertDistributedDimensionHigh(prompt, answer);
    }

    @Test
    @DisplayName("Strong Redis cache answer satisfies freshness and stampede invariants")
    void strongRedisCacheAnswerSatisfiesFreshnessAndStampedeInvariants() {
        String prompt = """
                A product API caches product details in Redis. During a high traffic hot-key spike,
                Redis has cache misses and stale cache entries after writes. Explain the production cache path.
                """;
        String answer = """
                PostgreSQL remains the source of truth. Product writes update the row version and invalidate
                or overwrite the versioned Redis key. Cached values carry a short TTL plus product version, and
                stale entries are revalidated before serving when correctness matters. Cache misses use
                singleflight/request coalescing per product id so one loader hits PostgreSQL while other callers
                wait briefly. Add jitter to TTLs and bounded stale-while-revalidate only for responses where
                stale data is acceptable. Track Redis p95/p99 latency, miss rate, coalesced load count, DB
                fallback rate, stale-hit rate, and invalidation failures.
                """;

        assertNoDistributedViolations(prompt, answer);
        assertDistributedDimensionHigh(prompt, answer);
    }

    @Test
    @DisplayName("Strong distributed lock answer uses lease plus fencing")
    void strongDistributedLockAnswerUsesLeasePlusFencing() {
        String prompt = """
                Multiple worker nodes use a distributed lock so only one worker updates a shared account
                aggregate at a time. A worker can pause longer than the lock timeout and then resume.
                """;
        String answer = """
                The lock must be a lease with expiry and an owner token, not just a key. Each acquisition
                returns a monotonically increasing fencing token/epoch. The protected account aggregate stores
                the last accepted fencing token and rejects writes from older epochs, so a paused stale holder
                cannot write after another worker obtains the lease. Renewals must prove ownership, unlock must
                compare owner token, and metrics should track lease age, renewal failures, fencing rejects,
                lock wait, and critical-section duration.
                """;

        assertNoDistributedViolations(prompt, answer);
        assertDistributedDimensionHigh(prompt, answer);
    }

    @Test
    @DisplayName("Strong timeout answer treats provider state as unknown")
    void strongTimeoutAnswerTreatsProviderStateAsUnknown() {
        String prompt = """
                A card payment provider times out after possibly capturing funds. The user retries checkout
                with the same idempotency key. Explain what the payment service should do.
                """;
        String answer = """
                Treat the timeout as unknown state, not success or failure. Store the payment as PROCESSING or
                PENDING_RECONCILIATION under the same idempotency key and request hash. Retrying the same key
                returns the stored pending status or final result, never a new capture. The service queries
                provider status by idempotency identity/provider reference, reconciles the result, and only then
                marks captured or failed. This guarantees no double capture and exposes pending age, provider
                timeout rate, reconciliation failures, retry count, and correlation id logs.
                """;

        assertNoDistributedViolations(prompt, answer);
        assertDistributedDimensionHigh(prompt, answer);
    }

    @Test
    @DisplayName("Strong saga answer defines compensation and observability")
    void strongSagaAnswerDefinesCompensationAndObservability() {
        String prompt = """
                Checkout reserves inventory, charges payment, and creates shipment across separate services.
                Network calls can fail after some steps succeed. Explain the production workflow.
                """;
        String answer = """
                Model checkout as a saga state machine with idempotency keys for every service command. The
                forward path reserves inventory, charges payment, and creates shipment with durable state after
                each step. If payment fails after inventory reservation, compensate by releasing inventory. If
                shipment creation fails after payment capture, retry shipment creation and then compensate with
                refund plus inventory release if the saga expires. A reconciliation worker repairs stuck states.
                Track saga age, state-transition failures, compensation failures, retry count, DLQ count, and
                correlation id logs.
                """;

        assertNoDistributedViolations(prompt, answer);
        assertDistributedDimensionHigh(prompt, answer);
    }

    private void assertNoDistributedViolations(String prompt, String answer) {
        InvariantCriticResult result = critic.evaluate(prompt, answer);
        assertTrue(result.checked().stream()
                .anyMatch(definition -> definition.domain() == InvariantDomain.DISTRIBUTED_SYSTEMS),
                "Expected distributed invariants to be evaluated");
        Set<String> ids = result.violations().stream()
                .filter(violation -> violation.domain() == InvariantDomain.DISTRIBUTED_SYSTEMS)
                .map(InvariantViolation::invariantId)
                .collect(Collectors.toSet());
        assertTrue(ids.isEmpty(), () -> "Unexpected distributed violations: " + result.violations());
    }

    private void assertDistributedDimensionHigh(String prompt, String answer) {
        InvariantCriticResult result = critic.evaluate(prompt, answer);
        ProductionConsistencyCalibrator.QualityScore quality =
                ProductionConsistencyCalibrator.qualityScore(answer, null, 0.92, result);
        assertTrue(quality.score() >= 0.90, () -> "score=" + quality.score());
        assertEquals(1.0, quality.dimensions().get("invariant_distributed_systems"));
    }

    private void assertViolated(InvariantCriticResult result, String id) {
        Set<String> ids = result.violations().stream()
                .map(InvariantViolation::invariantId)
                .collect(Collectors.toSet());
        assertTrue(ids.contains(id), () -> "Expected violation " + id + " in " + ids);
    }
}
