package com.acme.config_client_starter;

import com.acme.config_client_starter.client.ConfigServerClient;
import com.acme.config_client_starter.client.ConfigServerUnavailableException;
import com.acme.config_client_starter.configuration.ConfigClientProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Usa um servidor HTTP de verdade, local, no lugar da API. */
class ConfigServerClientTest {

    private HttpServer server;
    private final List<String> authorizations = new ArrayList<>();
    private Function<String, Reply> handler = query -> new Reply(500, "{}");

    private record Reply(int status, String body) {
    }

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
            Reply reply = handler.apply(exchange.getRequestURI().getQuery());
            byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(reply.status(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private ConfigServerClient client() {
        ConfigClientProperties properties = new ConfigClientProperties();
        properties.getServer().setBaseUrl("http://localhost:" + server.getAddress().getPort());
        properties.getServer().setUsername("reader");
        properties.getServer().setPassword("secret");
        properties.getResilience().setRetryDelay(Duration.ofMillis(10));
        return new ConfigServerClient(properties);
    }

    @Test
    void readsValueSendingCredentials() {
        handler = query -> new Reply(200, "{\"success\":true,\"data\":{\"key\":\"timeout\",\"value\":\"30\"}}");

        assertThat(client().fetchValue("loja", "dev", "timeout")).contains("30");
        assertThat(authorizations).containsExactly(
                "Basic " + Base64.getEncoder().encodeToString("reader:secret".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void readsAllPages() {
        handler = query -> query.startsWith("page=0")
                ? new Reply(200, "{\"success\":true,\"data\":{\"content\":[{\"key\":\"a\",\"value\":\"1\"}],\"last\":false}}")
                : new Reply(200, "{\"success\":true,\"data\":{\"content\":[{\"key\":\"b\",\"value\":\"2\"}],\"last\":true}}");

        assertThat(client().fetchAll("loja", "dev")).containsEntry("a", "1").containsEntry("b", "2");
    }

    @Test
    void notFoundFromTheApiMeansThereIsNoValue() {
        handler = query -> new Reply(404, "{\"success\":false,\"statusCode\":404}");

        assertThat(client().fetchValue("loja", "dev", "timeout")).isEmpty();
    }

    @Test
    void notFoundFromSomethingElseIsTreatedAsUnavailable() {
        handler = query -> new Reply(404, "{\"error\":\"Not Found\"}");

        assertThatThrownBy(() -> client().fetchValue("loja", "dev", "timeout"))
                .isInstanceOf(ConfigServerUnavailableException.class);
    }

    @Test
    void apiOfflineIsReportedAsUnavailable() {
        ConfigServerClient client = client();
        server.stop(0);

        assertThatThrownBy(() -> client.fetchValue("loja", "dev", "timeout"))
                .isInstanceOf(ConfigServerUnavailableException.class);
    }
}
