package com.council.provider.ollama;

import com.council.config.RestClientFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class OllamaDiagnosticsTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void diagnosticsUseTagsEndpointWithoutGeneration() throws Exception {
        String baseUrl = startTagsServer("{\"models\":[{\"name\":\"qwen2.5-coder:7b\"}]}");

        OllamaModelAvailability availability = service(baseUrl)
                .check(model("ollama-qwen-coder", "qwen2.5-coder:7b"));

        assertEquals(OllamaAvailabilityStatus.AVAILABLE, availability.status());
        assertTrue(availability.available());
        assertNull(availability.remediation());
    }

    @Test
    void missingModelDiagnosticIncludesPullCommand() throws Exception {
        String baseUrl = startTagsServer("{\"models\":[]}");

        OllamaModelAvailability availability = service(baseUrl)
                .check(model("ollama-deepseek", "deepseek-r1:8b"));

        assertEquals(OllamaAvailabilityStatus.MODEL_NOT_INSTALLED, availability.status());
        assertEquals("ollama pull deepseek-r1:8b", availability.remediation());
        assertTrue(availability.safeMessage().contains("Run: ollama pull deepseek-r1:8b"));
    }

    private OllamaModelAvailabilityService service(String baseUrl) {
        OllamaProviderProperties properties = new OllamaProviderProperties();
        properties.setBaseUrl(baseUrl);
        return new OllamaModelAvailabilityService(properties, new ObjectMapper(), new RestClientFactory());
    }

    private OllamaProviderProperties.ModelConfig model(String providerId, String model) {
        OllamaProviderProperties.ModelConfig config = new OllamaProviderProperties.ModelConfig();
        config.setProviderId(providerId);
        config.setModel(model);
        config.setEnabled(true);
        return config;
    }

    private String startTagsServer(String response) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/tags", exchange -> {
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
