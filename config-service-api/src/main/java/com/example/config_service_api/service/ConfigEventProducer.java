package com.example.config_service_api.service;

import com.acme.config_contract.ConfigChangeEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.example.config_service_api.config.KafkaProducerConfig;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Service
public class ConfigEventProducer {

    private static final Logger logger = LoggerFactory.getLogger(ConfigEventProducer.class);

    private final KafkaTemplate<String, ConfigChangeEvent> template;
    private final String topicName;

    public ConfigEventProducer(KafkaTemplate<String, ConfigChangeEvent> template,
                               KafkaProducerConfig kafkaConfig) {
        this.template = template;
        this.topicName = kafkaConfig.getTopicName();
    }

    /**
     * Publica o evento. Se houver uma transação aberta, espera o commit: assim o SDK
     * nunca recebe um valor que o banco acabou desfazendo.
     */
    public void sendConfigChange(ConfigChangeEvent event) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            publish(event);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                publish(event);
            }
        });
    }

    private void publish(ConfigChangeEvent event) {
        try {
            template.send(topicName, event.eventKey(), event).whenComplete((result, error) -> {
                if (error != null) {
                    logger.error("Falha ao publicar evento {} da chave {}", event.action(), event.eventKey(), error);
                }
            });
        } catch (Exception ex) {
            // O dado já está salvo: os SDKs o recebem na próxima sincronização periódica
            logger.error("Falha ao publicar evento {} da chave {}", event.action(), event.eventKey(), ex);
        }
    }
}
