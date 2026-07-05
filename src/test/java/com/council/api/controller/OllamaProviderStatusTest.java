package com.council.api.controller;

import com.council.api.dto.ProviderStatusResponse;
import com.council.config.CouncilProperties;
import com.council.config.ProviderMode;
import com.council.config.RestClientFactory;
import com.council.json.JsonResponseNormalizer;
import com.council.metrics.OrchestrationMetrics;
import com.council.metrics.ProviderScorecardService;
import com.council.provider.ProviderCallExecutor;
import com.council.provider.ProviderRegistry;
import com.council.provider.ResponseMapper;
import com.council.provider.blackbox.BlackboxAdapterFactory;
import com.council.provider.blackbox.BlackboxProviderProperties;
import com.council.provider.ollama.OllamaAdapterFactory;
import com.council.provider.ollama.OllamaModelAvailabilityService;
import com.council.provider.ollama.OllamaProviderProperties;
import com.council.provider.routing.ProviderConcurrencyLimiter;
import com.council.resilience.ProviderCircuitBreaker;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class OllamaProviderStatusTest {

    private HttpServer server;
    private AtomicInteger chatRequests = new AtomicInteger();

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void healthAndProviderStatusExposeOllamaModelState() throws Exception {
        String baseUrl = startTagsServer("""
                {"models":[{"name":"qwen2.5-coder:7b"}]}
                """);
        CouncilProperties properties = new CouncilProperties();
        properties.setProviderMode(ProviderMode.LOCAL_ONLY);
        properties.setProviders(new HashMap<>());
        properties.getRouting().setEnabled(true);
        properties.getRouting().setProviderRoutes(new HashMap<>());

        OllamaProviderProperties ollama = new OllamaProviderProperties();
        ollama.setBaseUrl(baseUrl);
        ollama.setModels(Map.of(
                "qwen", model("ollama-qwen-coder", "Ollama Qwen", "qwen2.5-coder:7b"),
                "deepseek", model("ollama-deepseek", "Ollama DeepSeek", "deepseek-r1:8b")
        ));

        OrchestrationMetrics metrics = new OrchestrationMetrics(new SimpleMeterRegistry());
        ProviderCircuitBreaker breaker = new ProviderCircuitBreaker(properties, metrics);
        ProviderCallExecutor executor = new ProviderCallExecutor(breaker, metrics, properties);
        ObjectMapper mapper = new ObjectMapper();
        RestClientFactory restClientFactory = new RestClientFactory();
        OllamaAdapterFactory ollamaFactory = new OllamaAdapterFactory(ollama, properties, mapper,
                mock(JsonResponseNormalizer.class), mock(ResponseMapper.class), executor, metrics,
                restClientFactory, new OllamaModelAvailabilityService(ollama, mapper, restClientFactory));
        BlackboxAdapterFactory blackboxFactory = new BlackboxAdapterFactory(new BlackboxProviderProperties(),
                properties, mapper, mock(JsonResponseNormalizer.class), mock(ResponseMapper.class), executor,
                metrics, mock(RestClientFactory.class));
        ProviderRegistry registry = new ProviderRegistry(List.of(), breaker, properties,
                new ProviderConcurrencyLimiter(), blackboxFactory, ollamaFactory);
        HealthController controller = new HealthController(registry, breaker, new ProviderConcurrencyLimiter(),
                mock(ProviderScorecardService.class), properties);

        List<ProviderStatusResponse> statuses = controller.providerStatus().getBody();
        ProviderStatusResponse qwen = statuses.stream()
                .filter(status -> status.provider().equals("ollama-qwen-coder"))
                .findFirst().orElseThrow();
        ProviderStatusResponse deepseek = statuses.stream()
                .filter(status -> status.provider().equals("ollama-deepseek"))
                .findFirst().orElseThrow();

        assertEquals("LOCAL", qwen.providerType());
        assertTrue(qwen.modelInstalled());
        assertTrue(qwen.available());
        assertNull(qwen.remediation());
        assertEquals("LOCAL", deepseek.providerType());
        assertFalse(deepseek.modelInstalled());
        assertFalse(deepseek.available());
        assertEquals("MODEL_NOT_INSTALLED", deepseek.failureReason());
        assertEquals("ollama pull deepseek-r1:8b", deepseek.remediation());

        Map<String, Object> health = controller.health().getBody();
        assertEquals("local_only", health.get("providerMode"));
        assertProviders(health, "configuredProviders", "ollama-qwen-coder", "ollama-deepseek");
        assertProviders(health, "routableProviders", "ollama-qwen-coder", "ollama-deepseek");
        assertEquals(List.of("ollama-qwen-coder"), health.get("usableProviders"));
        assertEquals(health.get("usableProviders"), health.get("availableProviders"));
        assertUnusableProvider(health, "ollama-deepseek", "MODEL_NOT_INSTALLED");
        @SuppressWarnings("unchecked")
        Map<String, Object> summary = (Map<String, Object>) health.get("providerHealthSummary");
        assertEquals(2, summary.get("configured"));
        assertEquals(2, summary.get("routable"));
        assertEquals(1, summary.get("usable"));
        assertEquals(1, summary.get("unusable"));
        @SuppressWarnings("unchecked")
        Map<String, Object> healthOllama = (Map<String, Object>) health.get("ollama");
        assertTrue(healthOllama.containsKey("ollama-qwen-coder"));
        assertEquals(0, chatRequests.get(), "health must not call Ollama /api/chat");
        String payload = mapper.writeValueAsString(statuses);
        assertFalse(payload.contains("apiKey"));
    }

    private OllamaProviderProperties.ModelConfig model(String providerId, String displayName, String model) {
        OllamaProviderProperties.ModelConfig config = new OllamaProviderProperties.ModelConfig();
        config.setEnabled(true);
        config.setProviderId(providerId);
        config.setDisplayName(displayName);
        config.setModel(model);
        return config;
    }

    private String startTagsServer(String response) throws IOException {
        chatRequests = new AtomicInteger();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/tags", exchange -> {
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.createContext("/api/chat", exchange -> {
            chatRequests.incrementAndGet();
            byte[] bytes = "{\"error\":\"generation should not run during health\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(500, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    // ── Degraded health tests for LOCAL_ONLY mode ──────────────────

    @Test
    void healthShowsDegradedWhenLocalOnlyAndAllOllamaUnavailable() throws Exception {
        // Ollama is running but none of the configured models are installed
        String baseUrl = startTagsServer("{\"models\":[{\"name\":\"unrelated-model:latest\"}]}");
        HealthController controller = buildController(baseUrl, true, Map.of(
                "qwen", model("ollama-qwen", "Qwen", "qwen2.5-coder:7b"),
                "deepseek", model("ollama-deepseek", "DeepSeek", "deepseek-r1:8b")
        ));

        Map<String, Object> health = controller.health().getBody();
        assertEquals("DEGRADED", health.get("status"));
        assertEquals("Provider mode is local_only but no local providers are currently usable.",
                health.get("degradedReason"));
        assertProviders(health, "configuredProviders", "ollama-qwen", "ollama-deepseek");
        assertProviders(health, "routableProviders", "ollama-qwen", "ollama-deepseek");
        assertEquals(List.of(), health.get("usableProviders"));
        assertEquals(List.of(), health.get("availableProviders"));
        assertUnusableProvider(health, "ollama-qwen", "MODEL_NOT_INSTALLED");
        assertUnusableProvider(health, "ollama-deepseek", "MODEL_NOT_INSTALLED");
        assertEquals(0, chatRequests.get(), "health must not call Ollama /api/chat");
    }

    @Test
    void healthShowsDegradedWhenLocalOnlyAndOllamaNotRunning() throws Exception {
        // Point at an unreachable port — Ollama is not running
        String unreachableUrl = "http://127.0.0.1:1";
        HealthController controller = buildController(unreachableUrl, true, Map.of(
                "qwen", model("ollama-qwen", "Qwen", "qwen2.5-coder:7b")
        ));

        Map<String, Object> health = controller.health().getBody();
        assertEquals("DEGRADED", health.get("status"));
        assertEquals("Provider mode is local_only but no local providers are currently usable.",
                health.get("degradedReason"));
        assertEquals(List.of("ollama-qwen"), health.get("configuredProviders"));
        assertEquals(List.of("ollama-qwen"), health.get("routableProviders"));
        assertEquals(List.of(), health.get("usableProviders"));
        assertEquals(List.of(), health.get("availableProviders"));
        assertUnusableProvider(health, "ollama-qwen", "OLLAMA_NOT_RUNNING");
    }

    @Test
    void healthShowsDegradedWhenLocalOnlyAndOllamaDisabled() throws Exception {
        // Ollama family is disabled entirely
        HealthController controller = buildController("http://localhost:11434", false, Map.of(
                "qwen", model("ollama-qwen", "Qwen", "qwen2.5-coder:7b")
        ));

        Map<String, Object> health = controller.health().getBody();
        assertEquals("DEGRADED", health.get("status"));
        assertEquals("Provider mode is local_only but no local providers are currently usable.",
                health.get("degradedReason"));
        assertEquals(List.of(), health.get("configuredProviders"));
        assertEquals(List.of(), health.get("routableProviders"));
        assertEquals(List.of(), health.get("usableProviders"));
        assertEquals(List.of(), health.get("availableProviders"));
    }

    @Test
    void healthNoDegradedReasonWhenAtLeastOneOllamaUsable() throws Exception {
        // One model is installed, one is not — at least one is usable
        String baseUrl = startTagsServer("{\"models\":[{\"name\":\"qwen2.5-coder:7b\"}]}");
        HealthController controller = buildController(baseUrl, true, Map.of(
                "qwen", model("ollama-qwen", "Qwen", "qwen2.5-coder:7b"),
                "deepseek", model("ollama-deepseek", "DeepSeek", "deepseek-r1:8b")
        ));

        Map<String, Object> health = controller.health().getBody();
        assertEquals("UP", health.get("status"));
        assertNull(health.get("degradedReason"), "degradedReason should be absent");
        assertEquals(List.of("ollama-qwen"), health.get("usableProviders"));
        assertEquals(health.get("usableProviders"), health.get("availableProviders"));
        assertUnusableProvider(health, "ollama-deepseek", "MODEL_NOT_INSTALLED");
        assertEquals("sequential", health.get("localExecutionMode"));
        Map<String, Object> research = (Map<String, Object>) health.get("research");
        assertEquals("prompt_only", research.get("mode"));
        assertEquals(false, research.get("externalAllowed"));
    }

    @SuppressWarnings("unchecked")
    private void assertUnusableProvider(Map<String, Object> health, String provider, String reason) {
        List<Map<String, Object>> unusable = (List<Map<String, Object>>) health.get("unusableProviders");
        Map<String, Object> match = unusable.stream()
                .filter(entry -> provider.equals(entry.get("provider")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected unusable provider " + provider));
        assertEquals(reason, match.get("reason"));
    }

    @SuppressWarnings("unchecked")
    private void assertProviders(Map<String, Object> health, String field, String... providers) {
        assertEquals(new java.util.HashSet<>(List.of(providers)),
                new java.util.HashSet<>((List<String>) health.get(field)));
    }

    // ── Shared builder ─────────────────────────────────────────────

    private HealthController buildController(String baseUrl, boolean ollamaEnabled,
                                             Map<String, OllamaProviderProperties.ModelConfig> models) {
        CouncilProperties properties = new CouncilProperties();
        properties.setProviderMode(ProviderMode.LOCAL_ONLY);
        properties.setProviders(new HashMap<>());
        properties.getRouting().setEnabled(true);
        properties.getRouting().setProviderRoutes(new HashMap<>());

        OllamaProviderProperties ollama = new OllamaProviderProperties();
        ollama.setBaseUrl(baseUrl);
        ollama.setEnabled(ollamaEnabled);
        ollama.setModels(models);

        OrchestrationMetrics metrics = new OrchestrationMetrics(new SimpleMeterRegistry());
        ProviderCircuitBreaker breaker = new ProviderCircuitBreaker(properties, metrics);
        ProviderCallExecutor executor = new ProviderCallExecutor(breaker, metrics, properties);
        ObjectMapper mapper = new ObjectMapper();
        RestClientFactory restClientFactory = new RestClientFactory();
        OllamaAdapterFactory ollamaFactory = new OllamaAdapterFactory(ollama, properties, mapper,
                mock(JsonResponseNormalizer.class), mock(ResponseMapper.class), executor, metrics,
                restClientFactory, new OllamaModelAvailabilityService(ollama, mapper, restClientFactory));
        BlackboxAdapterFactory blackboxFactory = new BlackboxAdapterFactory(new BlackboxProviderProperties(),
                properties, mapper, mock(JsonResponseNormalizer.class), mock(ResponseMapper.class), executor,
                metrics, mock(RestClientFactory.class));
        ProviderRegistry registry = new ProviderRegistry(List.of(), breaker, properties,
                new ProviderConcurrencyLimiter(), blackboxFactory, ollamaFactory);
        return new HealthController(registry, breaker, new ProviderConcurrencyLimiter(),
                mock(ProviderScorecardService.class), properties);
    }
}
