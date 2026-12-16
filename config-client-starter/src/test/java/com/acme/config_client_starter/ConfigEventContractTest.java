package com.acme.config_client_starter;

import com.acme.config_client_starter.configuration.ConfigClientProperties;
import com.acme.config_client_starter.consumer.KafkaConfigConsumer;
import com.acme.config_client_starter.service.ConfigService;
import com.acme.config_contract.ConfigChangeEvent;
import com.acme.config_contract.ConfigEventContract;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.serializer.JsonSerializer;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Contrato entre API e SDK: o que o serializador da API escreve no Kafka precisa ser
 * entendido pelo consumidor do SDK.
 */
class ConfigEventContractTest {

    private final ConfigService configService = mock(ConfigService.class);
    private final KafkaConfigConsumer consumer = new KafkaConfigConsumer(configService, new ConfigClientProperties());

    /** Mesmo serializador configurado no produtor da API. */
    private String publishedByApi(String action, String value) {
        ConfigChangeEvent event = new ConfigChangeEvent(action, UUID.randomUUID(), "loja", "dev", "timeout",
                value, Instant.now(), "admin");
        try (JsonSerializer<ConfigChangeEvent> serializer = new JsonSerializer<>()) {
            return new String(serializer.serialize(ConfigEventContract.DEFAULT_TOPIC, event), StandardCharsets.UTF_8);
        }
    }

    @Test
    void wireFormatHasTheAgreedFieldNames() throws Exception {
        List<String> fields = new ArrayList<>();
        new ObjectMapper().readTree(publishedByApi(ConfigEventContract.ACTION_UPDATE, "60"))
                .fieldNames().forEachRemaining(fields::add);

        assertThat(fields).containsExactlyInAnyOrder(
                "action", "configId", "namespace", "environment", "key", "value", "timestamp", "changedBy");
    }

    @Test
    void sdkAppliesAnUpdatePublishedByTheApi() {
        when(configService.isWatched("loja", "dev")).thenReturn(true);

        consumer.handle(publishedByApi(ConfigEventContract.ACTION_UPDATE, "60"));

        verify(configService).applyChange("loja", "dev", "timeout", "60");
    }

    @Test
    void sdkAppliesADeletePublishedByTheApi() {
        when(configService.isWatched("loja", "dev")).thenReturn(true);

        consumer.handle(publishedByApi(ConfigEventContract.ACTION_DELETE, null));

        verify(configService).applyChange("loja", "dev", "timeout", null);
    }

    @Test
    void sdkIgnoresOtherApplicationsAndBrokenMessages() {
        consumer.handle(publishedByApi(ConfigEventContract.ACTION_UPDATE, "60"));
        consumer.handle("isto não é json");

        verify(configService, never()).applyChange(any(), any(), any(), any());
    }
}
