package com.example.config_service_api.service;

import com.acme.config_contract.ConfigChangeEvent;
import com.acme.config_contract.ConfigEventContract;
import com.example.config_service_api.config.KafkaProducerConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConfigEventProducerTest {

    @Mock KafkaTemplate<String, ConfigChangeEvent> template;
    @Mock KafkaProducerConfig kafkaConfig;

    private final ConfigChangeEvent event = new ConfigChangeEvent(ConfigEventContract.ACTION_UPDATE,
            UUID.randomUUID(), "loja", "dev", "timeout", "60", Instant.now(), "admin");
    private ConfigEventProducer producer;

    @BeforeEach
    void setUp() {
        when(kafkaConfig.getTopicName()).thenReturn(ConfigEventContract.DEFAULT_TOPIC);
        producer = new ConfigEventProducer(template, kafkaConfig);
    }

    @AfterEach
    void clearTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private void kafkaAccepts() {
        when(template.send(anyString(), anyString(), any())).thenReturn(new CompletableFuture<>());
    }

    @Test
    void sendsImmediatelyWithoutTransaction() {
        kafkaAccepts();

        producer.sendConfigChange(event);

        verify(template).send(ConfigEventContract.DEFAULT_TOPIC, "loja:dev:timeout", event);
    }

    @Test
    void waitsForCommitWhenInsideTransaction() {
        kafkaAccepts();
        TransactionSynchronizationManager.initSynchronization();

        producer.sendConfigChange(event);
        verify(template, never()).send(anyString(), anyString(), any());

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(template).send(ConfigEventContract.DEFAULT_TOPIC, event.eventKey(), event);
    }
}
