package com.council.api.controller;

import com.council.api.dto.ErrorResponse;
import com.council.api.dto.ProviderStatusResponse;
import com.council.api.dto.ProviderScorecardResponse;
import com.council.config.CouncilProperties;
import com.council.config.ProviderMode;
import com.council.metrics.ProviderScorecardService;
import com.council.orchestrator.LocalProviderExecutionPolicy;
import com.council.provider.LlmAdapter;
import com.council.provider.ProviderPreflightAware;
import com.council.provider.ProviderRegistry;
import com.council.provider.ProviderStatusAware;
import com.council.provider.ProviderStatusDetails;
import com.council.provider.routing.ProviderConcurrencyLimiter;
import com.council.provider.routing.ProviderDescriptor;
import com.council.provider.routing.ProviderRole;
import com.council.resilience.ProviderCircuitBreaker;
import com.council.resilience.ProviderCooldownState;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Operational endpoints: health status, custom metrics summary, and provider status.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Operations", description = "Health, metrics, and provider management")
public class HealthController {

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);

    private final ProviderRegistry registry;
    private final ProviderCircuitBreaker circuitBreaker;
    private final ProviderConcurrencyLimiter concurrencyLimiter;
    private final ProviderScorecardService scorecardService;
    private final CouncilProperties properties;

    public HealthController(ProviderRegistry registry,
                            ProviderCircuitBreaker circuitBreaker,
                            ProviderConcurrencyLimiter concurrencyLimiter,
                            ProviderScorecardService scorecardService,
                            CouncilProperties properties) {
        this.registry = registry;
        this.circuitBreaker = circuitBreaker;
        this.concurrencyLimiter = concurrencyLimiter;
        this.scorecardService = scorecardService;
        this.properties = properties;
    }

    /* ── GET /providers/status ─────────────────────────────────────── */

    @GetMapping("/providers/status")
    public ResponseEntity<List<ProviderStatusResponse>> providerStatus(
            @RequestParam(defaultValue = "false") boolean refreshPreflight) {
        // Build descriptor map for routing metadata (if routing enabled)
        Map<String, ProviderDescriptor> descriptorMap = registry.isRoutingEnabled()
                ? registry.buildDescriptors().stream()
                    .collect(Collectors.toMap(ProviderDescriptor::name, Function.identity()))
                : Map.of();

        List<ProviderStatusResponse> statuses = registry.getAllAdapters().entrySet().stream()
                .map(entry -> {
                    String name = entry.getKey();
                    LlmAdapter adapter = entry.getValue();
                    ProviderCooldownState state = circuitBreaker.getState(name);
                    ProviderDescriptor desc = descriptorMap.get(name);
                    ProviderStatusDetails details = providerStatusDetails(adapter, refreshPreflight);
                    boolean enabled = details == null ? adapter.isEnabled() : details.enabled();

                    if (desc != null) {
                        return new ProviderStatusResponse(
                                name,
                                adapter.modelName(),
                                enabled,
                                state.isInCooldown(),
                                formatInstant(state.getCooldownUntil()),
                                state.getConsecutive429Count(),
                                state.getRecentFailureRate(),
                                state.getTotalSuccesses(),
                                state.getTotalFailures(),
                                formatInstant(state.getLastSuccessAt()),
                                formatInstant(state.getLastFailureAt()),
                                desc.roles().stream().map(Enum::name).toList(),
                                desc.priority(),
                                desc.maxConcurrency(),
                                concurrencyLimiter.availablePermits(name),
                                desc.fallbackProviders(),
                                desc.isAvailableForRouting(),
                                details == null ? null : details.displayName(),
                                details == null ? null : details.configured(),
                                details == null ? null : details.available(),
                                details == null ? null : details.baseUrl(),
                                details == null ? null : details.failureReason(),
                                details == null ? null : details.timeoutMsConfigured(),
                                details == null ? null : details.timeoutSource(),
                                details == null ? null : details.configWarnings(),
                                details == null ? null : details.preflightStatus(),
                                details == null ? null : details.preflightFailureCategory(),
                                details == null ? null : details.preflightSafeMessage(),
                                details == null ? null : details.preflightCheckedAt(),
                                details == null ? null : details.preflightLatencyMs(),
                                details == null ? null : details.providerType(),
                                details == null ? null : details.modelInstalled(),
                                details == null ? null : details.remediation()
                        );
                    } else {
                        return new ProviderStatusResponse(
                                name,
                                adapter.modelName(),
                                enabled,
                                state.isInCooldown(),
                                formatInstant(state.getCooldownUntil()),
                                state.getConsecutive429Count(),
                                state.getRecentFailureRate(),
                                state.getTotalSuccesses(),
                                state.getTotalFailures(),
                                formatInstant(state.getLastSuccessAt()),
                                formatInstant(state.getLastFailureAt()),
                                null, null, null, null, null, null,
                                details == null ? null : details.displayName(),
                                details == null ? null : details.configured(),
                                details == null ? null : details.available(),
                                details == null ? null : details.baseUrl(),
                                details == null ? null : details.failureReason(),
                                details == null ? null : details.timeoutMsConfigured(),
                                details == null ? null : details.timeoutSource(),
                                details == null ? null : details.configWarnings(),
                                details == null ? null : details.preflightStatus(),
                                details == null ? null : details.preflightFailureCategory(),
                                details == null ? null : details.preflightSafeMessage(),
                                details == null ? null : details.preflightCheckedAt(),
                                details == null ? null : details.preflightLatencyMs(),
                                details == null ? null : details.providerType(),
                                details == null ? null : details.modelInstalled(),
                                details == null ? null : details.remediation()
                        );
                    }
                })
                .toList();
        return ResponseEntity.ok(statuses);
    }

    public ResponseEntity<List<ProviderStatusResponse>> providerStatus() {
        return providerStatus(false);
    }

    @PostMapping("/providers/preflight")
    public ResponseEntity<List<ProviderStatusResponse>> refreshProviderPreflight() {
        return providerStatus(true);
    }

    @GetMapping("/providers/scorecards")
    public ResponseEntity<List<ProviderScorecardResponse>> providerScorecards(
            @RequestParam(defaultValue = "200") int limit) {
        return ResponseEntity.ok(scorecardService.scorecards(limit));
    }

    /* ── GET /health ───────────────────────────────────────────────── */

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        ProviderHealthSnapshot providerHealth = providerHealthSnapshot();
        Map<String, Object> ollamaStatus = ollamaAvailability(providerHealth);

        String status = providerHealth.usableProviders().isEmpty() ? "DEGRADED" : "UP";
        String degradedReason = null;

        // In LOCAL_ONLY mode, derive degraded health from the Ollama provider
        // status map - not just from adapter.isEnabled(). Ollama adapters can
        // report enabled=true while their model is missing or server is down.
        if (properties.getProviderMode() == ProviderMode.LOCAL_ONLY) {
            boolean anyLocalUsable = providerHealth.usableProviders().stream()
                    .anyMatch(ProviderMode::isLocalProvider);
            if (!anyLocalUsable) {
                status = "DEGRADED";
                degradedReason = "Provider mode is local_only but no local providers are currently usable.";
            }
        } else if (providerHealth.usableProviders().isEmpty()) {
            degradedReason = "No providers are currently usable.";
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status);
        if (degradedReason != null) {
            body.put("degradedReason", degradedReason);
        }
        body.put("configuredProviders", providerHealth.configuredProviders());
        body.put("routableProviders", providerHealth.routableProviders());
        body.put("usableProviders", providerHealth.usableProviders());
        body.put("unusableProviders", providerHealth.unusableProviders());
        body.put("providerHealthSummary", providerHealth.summary());
        // Backward-compatible alias. From this release, "available" means usable right now.
        body.put("availableProviders", providerHealth.usableProviders());
        body.put("providerMode", properties.getProviderMode().configValue());
        body.put("localExecutionMode", new LocalProviderExecutionPolicy(properties.getOrchestrator())
                .decide(properties.getProviderMode()).modeValue());
        body.put("routingEnabled", registry.isRoutingEnabled());
        body.put("research", researchAvailability());
        body.put("blackbox", blackboxAvailability(providerHealth));
        body.put("ollama", ollamaStatus);

        Map<String, Object> cooldowns = new LinkedHashMap<>();
        circuitBreaker.getAllStates().forEach((name, state) -> {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("inCooldown", state.isInCooldown());
            s.put("consecutive429s", state.getConsecutive429Count());
            s.put("cooldownUntil", state.getCooldownUntil().toString());
            s.put("failureRate", state.getRecentFailureRate());
            cooldowns.put(name, s);
        });
        body.put("cooldownStates", cooldowns);

        return ResponseEntity.ok(body);
    }

    private ProviderHealthSnapshot providerHealthSnapshot() {
        Map<String, LlmAdapter> adapters = registry.getAllAdapters();
        Map<String, ProviderDescriptor> descriptorMap = registry.isRoutingEnabled()
                ? registry.buildDescriptors().stream()
                    .collect(Collectors.toMap(ProviderDescriptor::name, Function.identity()))
                : Map.of();
        List<ProviderHealthEntry> entries = adapters.entrySet().stream()
                .map(entry -> providerHealthEntry(entry.getKey(), entry.getValue(), descriptorMap.get(entry.getKey())))
                .toList();

        List<String> configured = entries.stream()
                .filter(ProviderHealthEntry::configured)
                .map(ProviderHealthEntry::provider)
                .toList();
        List<String> routable = entries.stream()
                .filter(ProviderHealthEntry::routable)
                .map(ProviderHealthEntry::provider)
                .toList();
        List<String> usable = entries.stream()
                .filter(ProviderHealthEntry::usable)
                .map(ProviderHealthEntry::provider)
                .toList();
        List<Map<String, Object>> unusable = entries.stream()
                .filter(entry -> entry.configured() && entry.inCurrentMode() && !entry.usable())
                .map(this::unusableProvider)
                .toList();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("configured", configured.size());
        summary.put("routable", routable.size());
        summary.put("usable", usable.size());
        summary.put("unusable", unusable.size());

        return new ProviderHealthSnapshot(entries, configured, routable, usable, unusable, summary);
    }

    private ProviderHealthEntry providerHealthEntry(String providerId,
                                                    LlmAdapter adapter,
                                                    ProviderDescriptor descriptor) {
        ProviderStatusDetails details = providerStatusDetails(adapter, false);
        boolean configured = configuredForHealth(adapter, details);
        boolean inCurrentMode = registry.isAllowedInCurrentMode(providerId);
        ProviderCooldownState cooldown = circuitBreaker.getState(providerId);
        boolean hasDraftRole = descriptor == null || descriptor.hasRole(ProviderRole.DRAFT);
        boolean routeEligible = configured && inCurrentMode && hasDraftRole;
        boolean descriptorRoutable = descriptor == null
                ? adapter.isEnabled()
                : descriptor.isAvailableForRouting();
        boolean routable = routeEligible && descriptorRoutable;
        boolean usable = routeEligible && !cooldown.isInCooldown() && providerUsable(adapter, details);
        String reason = usable ? null : unusableReason(adapter, details, descriptor, inCurrentMode, cooldown);
        return new ProviderHealthEntry(providerId, adapter, descriptor, details, configured,
                inCurrentMode, routable, usable, reason);
    }

    private boolean configuredForHealth(LlmAdapter adapter, ProviderStatusDetails details) {
        if (details != null) {
            return details.enabled() || details.configured();
        }
        return adapter.isEnabled();
    }

    private boolean providerUsable(LlmAdapter adapter, ProviderStatusDetails details) {
        if (details != null) {
            return details.enabled() && details.available();
        }
        return adapter.isEnabled();
    }

    private String unusableReason(LlmAdapter adapter,
                                  ProviderStatusDetails details,
                                  ProviderDescriptor descriptor,
                                  boolean inCurrentMode,
                                  ProviderCooldownState cooldown) {
        if (!inCurrentMode) {
            return "CONFIG_INVALID";
        }
        if (cooldown != null && cooldown.isInCooldown()) {
            return "CIRCUIT_OPEN";
        }
        if (details != null) {
            if (details.failureReason() != null && !details.failureReason().isBlank()) {
                return details.failureReason();
            }
            if (Boolean.FALSE.equals(details.modelInstalled())) {
                return "MODEL_NOT_INSTALLED";
            }
            if (!details.configured() && details.enabled()) {
                return "API_KEY_MISSING";
            }
            if (!details.enabled()) {
                return "CONFIG_INVALID";
            }
            if (!details.available()) {
                return "UNKNOWN";
            }
        }
        if (descriptor != null && !descriptor.isAvailableForRouting()) {
            return descriptor.inCooldown() ? "CIRCUIT_OPEN" : "CONFIG_INVALID";
        }
        if (!adapter.isEnabled()) {
            return "CONFIG_INVALID";
        }
        return "UNKNOWN";
    }

    private Map<String, Object> unusableProvider(ProviderHealthEntry entry) {
        Map<String, Object> provider = new LinkedHashMap<>();
        provider.put("provider", entry.provider());
        provider.put("model", entry.adapter().modelName());
        provider.put("reason", entry.unusableReason() == null ? "UNKNOWN" : entry.unusableReason());
        provider.put("routable", entry.routable());
        if (entry.details() != null) {
            provider.put("displayName", entry.details().displayName());
            provider.put("providerType", entry.details().providerType());
            provider.put("failureReason", entry.details().failureReason());
            provider.put("modelInstalled", entry.details().modelInstalled());
            provider.put("remediation", entry.details().remediation());
        }
        return provider;
    }

    private Map<String, Object> blackboxAvailability(ProviderHealthSnapshot snapshot) {
        Map<String, Object> providers = new LinkedHashMap<>();
        snapshot.entries().forEach(entry -> {
            String providerId = entry.provider();
            ProviderStatusDetails details = entry.details();
            if (details == null || !providerId.startsWith("blackbox-")) {
                return;
            }
            Map<String, Object> provider = new LinkedHashMap<>();
            provider.put("displayName", details.displayName());
            provider.put("configured", details.configured());
            provider.put("enabled", details.enabled());
            provider.put("available", details.available());
            provider.put("model", entry.adapter().modelName());
            provider.put("baseUrl", details.baseUrl());
            provider.put("failureReason", details.failureReason());
            provider.put("timeoutMsConfigured", details.timeoutMsConfigured());
            provider.put("timeoutSource", details.timeoutSource());
            provider.put("configWarnings", details.configWarnings());
            provider.put("preflightStatus", details.preflightStatus());
            provider.put("preflightFailureCategory", details.preflightFailureCategory());
            provider.put("preflightSafeMessage", details.preflightSafeMessage());
            provider.put("preflightCheckedAt", details.preflightCheckedAt());
            provider.put("preflightLatencyMs", details.preflightLatencyMs());
            providers.put(providerId, provider);
        });
        return providers;
    }

    private Map<String, Object> ollamaAvailability(ProviderHealthSnapshot snapshot) {
        Map<String, Object> providers = new LinkedHashMap<>();
        snapshot.entries().forEach(entry -> {
            String providerId = entry.provider();
            ProviderStatusDetails details = entry.details();
            if (details == null || !providerId.startsWith("ollama-")) {
                return;
            }
            Map<String, Object> provider = new LinkedHashMap<>();
            provider.put("displayName", details.displayName());
            provider.put("providerType", details.providerType());
            provider.put("configured", details.configured());
            provider.put("enabled", details.enabled());
            provider.put("available", details.available());
            provider.put("model", entry.adapter().modelName());
            provider.put("baseUrl", details.baseUrl());
            provider.put("modelInstalled", details.modelInstalled());
            provider.put("failureReason", details.failureReason());
            provider.put("remediation", details.remediation());
            provider.put("timeoutMsConfigured", details.timeoutMsConfigured());
            provider.put("timeoutSource", details.timeoutSource());
            provider.put("preflightStatus", details.preflightStatus());
            provider.put("preflightFailureCategory", details.preflightFailureCategory());
            provider.put("preflightSafeMessage", details.preflightSafeMessage());
            provider.put("preflightCheckedAt", details.preflightCheckedAt());
            provider.put("preflightLatencyMs", details.preflightLatencyMs());
            providers.put(providerId, provider);
        });
        return providers;
    }

    private ProviderStatusDetails providerStatusDetails(LlmAdapter adapter, boolean refreshPreflight) {
        if (refreshPreflight && adapter instanceof ProviderPreflightAware preflightAware) {
            return preflightAware.runPreflight();
        }
        return adapter instanceof ProviderStatusAware statusAware ? statusAware.providerStatusDetails() : null;
    }

    private Map<String, Object> researchAvailability() {
        CouncilProperties.ResearchConfig research = properties.getResearch();
        boolean enabled = research.isEnabled();
        boolean configured = research.getApiKey() != null && !research.getApiKey().isBlank();
        String effectiveMode = research.getMode() == com.council.config.ResearchMode.AUTO
                ? (properties.getProviderMode() == ProviderMode.LOCAL_ONLY ? "prompt_only" : "mixed")
                : research.getMode().configValue();
        boolean externalAllowed = enabled
                && configured
                && !"prompt_only".equals(effectiveMode)
                && (properties.getProviderMode() != ProviderMode.LOCAL_ONLY || research.isExternalResearchEnabled());
        boolean available = enabled && (configured || properties.getProviderMode() == ProviderMode.LOCAL_ONLY);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enabled", enabled);
        body.put("mode", effectiveMode);
        body.put("externalResearchEnabled", research.isExternalResearchEnabled());
        body.put("externalAllowed", externalAllowed);
        body.put("provider", research.getProvider());
        body.put("configured", configured);
        body.put("available", available);
        body.put("timeoutSeconds", research.getTimeoutSeconds());
        body.put("maxResults", research.getMaxResults());
        if (!enabled) {
            body.put("reason", "Research mode is disabled");
        } else if (properties.getProviderMode() == ProviderMode.LOCAL_ONLY && !externalAllowed) {
            body.put("reason", "Prompt-provided evidence mode; external research is skipped by local_only policy");
        } else if (!configured) {
            body.put("reason", "TAVILY_API_KEY is not configured");
        } else {
            body.put("reason", "Research provider is configured");
        }
        return body;
    }

    /* ── GET /metrics ───────────────────────────────────────────────── */

    @GetMapping("/metrics")
    public ResponseEntity<Map<String, Object>> metrics() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", "Use /actuator/prometheus for full Prometheus metrics");

        Map<String, Object> providers = new LinkedHashMap<>();
        registry.getAllAdapters().forEach((name, adapter) -> {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("enabled", adapter.isEnabled());
            p.put("inCooldown", circuitBreaker.isInCooldown(name));
            ProviderCooldownState state = circuitBreaker.getState(name);
            p.put("consecutive429s", state.getConsecutive429Count());
            p.put("failureRate", state.getRecentFailureRate());
            providers.put(name, p);
        });
        body.put("providers", providers);

        return ResponseEntity.ok(body);
    }

    /* ── POST /providers/{name}/reset-cooldown ─────────────────────── */

    @PostMapping("/providers/{name}/reset-cooldown")
    public ResponseEntity<?> resetCooldown(@PathVariable String name) {
        if (registry.getAdapter(name).isEmpty() && !registry.getAllAdapters().containsKey(name)) {
            return ResponseEntity.status(404)
                    .body(ErrorResponse.of("NOT_FOUND", "Unknown provider: " + name));
        }
        circuitBreaker.getState(name).resetCooldown();
        log.info("[admin] Cooldown reset for provider '{}'", name);
        return ResponseEntity.ok(Map.of(
                "provider", name,
                "cooldownReset", true,
                "message", "Cooldown cleared for " + name
        ));
    }

    private static String formatInstant(Instant instant) {
        if (instant == null || Instant.EPOCH.equals(instant)) return null;
        return instant.toString();
    }

    private record ProviderHealthEntry(String provider,
                                       LlmAdapter adapter,
                                       ProviderDescriptor descriptor,
                                       ProviderStatusDetails details,
                                       boolean configured,
                                       boolean inCurrentMode,
                                       boolean routable,
                                       boolean usable,
                                       String unusableReason) {
    }

    private record ProviderHealthSnapshot(List<ProviderHealthEntry> entries,
                                          List<String> configuredProviders,
                                          List<String> routableProviders,
                                          List<String> usableProviders,
                                          List<Map<String, Object>> unusableProviders,
                                          Map<String, Object> summary) {
    }
}
