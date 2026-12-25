package com.novabank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "management.opentelemetry.tracing.export.schedule-delay=100ms",
        // Le contexte reste en cache après l'arrêt du collecteur : l'export périodique échouerait.
        "management.otlp.metrics.export.enabled=false"})
@AutoConfigureMockMvc
@AutoConfigureTracing
@ActiveProfiles("obs")
@Import(TestcontainersConfiguration.class)
class ObservabilityTest {

    private static final BlockingQueue<String> TRACES = new LinkedBlockingQueue<>();
    private static final HttpServer COLLECTOR = startCollector();

    @Autowired
    MockMvc mvc;

    @DynamicPropertySource
    static void collector(DynamicPropertyRegistry registry) {
        registry.add("OTLP_BASE_URL", () -> "http://localhost:" + COLLECTOR.getAddress().getPort());
    }

    @AfterAll
    static void stopCollector() {
        COLLECTOR.stop(0);
    }

    @Test
    void AC10_shouldExportTraceForMeWithoutPersonalData() throws Exception {
        mvc.perform(get("/api/v1/me").with(oidcLogin().idToken(token -> token.subject("alice-id")
                        .claim("preferred_username", "alice").claim("email", "alice@example.test"))))
                .andExpect(status().isOk());

        String trace = awaitTraceContaining("/api/v1/me");
        assertThat(trace).contains("ebank").doesNotContain("alice", "id-token");
    }

    private static String awaitTraceContaining(String text) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        StringBuilder received = new StringBuilder();
        while (Instant.now().isBefore(deadline) && received.indexOf(text) < 0) {
            String batch = TRACES.poll(500, TimeUnit.MILLISECONDS);
            if (batch != null) {
                received.append(batch);
            }
        }
        assertThat(received).contains(text);
        return received.toString();
    }

    /** Le corps est du protobuf, mais les chaînes y restent lisibles telles quelles. */
    private static HttpServer startCollector() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
                if (exchange.getRequestURI().getPath().equals("/v1/traces")) {
                    TRACES.add(body);
                }
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
