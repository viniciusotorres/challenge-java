package com.acme.config_client_starter.consumer;

import com.acme.config_client_starter.configuration.ConfigClientProperties;
import com.acme.config_client_starter.service.ConfigService;
import com.acme.config_contract.ConfigChangeEvent;
import com.acme.config_contract.ConfigEventContract;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import reactor.core.Disposable;
import reactor.core.scheduler.Schedulers;
import reactor.kafka.receiver.KafkaReceiver;
import reactor.kafka.receiver.ReceiverOptions;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;

/**
 * Recebe os eventos de mudança. É um SmartLifecycle para começar somente depois que todos
 * os beans existem, e assim nenhum evento chega antes de haver quem o escute.
 */
public class KafkaConfigConsumer implements SmartLifecycle {

    private static final Logger logger = LoggerFactory.getLogger(KafkaConfigConsumer.class);
    private static final Duration RETRY_MIN_BACKOFF = Duration.ofSeconds(5);
    private static final Duration RETRY_MAX_BACKOFF = Duration.ofSeconds(30);
    private static final String OFFSET_RESET = "latest";

    private final ConfigService configService;
    private final ConfigClientProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private volatile Disposable subscription;

    public KafkaConfigConsumer(ConfigService configService, ConfigClientProperties properties) {
        this.configService = configService;
        this.properties = properties;
    }

    @Override
    public void start() {
        ReceiverOptions<String, String> options = ReceiverOptions.<String, String>create(consumerProperties())
                .subscription(Collections.singleton(properties.getKafka().getTopic()))
                // Ao (re)conectar, busca o que mudou enquanto não estávamos ouvindo
                .addAssignListener(partitions -> Schedulers.boundedElastic().schedule(configService::syncAll));

        subscription = KafkaReceiver.create(options)
                .receive()
                .doOnNext(record -> {
                    handle(record.value());
                    record.receiverOffset().acknowledge();
                })
                .doOnError(error -> logger.error("Erro no consumidor Kafka, tentando de novo", error))
                .retryWhen(Retry.backoff(Long.MAX_VALUE, RETRY_MIN_BACKOFF).maxBackoff(RETRY_MAX_BACKOFF))
                .subscribe();
    }

    /** Trata uma mensagem. Uma mensagem inválida é registrada e ignorada, sem parar o consumo. */
    public void handle(String message) {
        try {
            ConfigChangeEvent event = objectMapper.readValue(message, ConfigChangeEvent.class);
            if (!configService.isWatched(event.namespace(), event.environment())) {
                return;
            }
            String value = ConfigEventContract.ACTION_DELETE.equals(event.action()) ? null : event.value();
            configService.applyChange(event.namespace(), event.environment(), event.key(), value);
        } catch (JsonProcessingException e) {
            logger.error("Mensagem ignorada: formato inválido", e);
        } catch (RuntimeException e) {
            logger.error("Erro ao aplicar evento de configuração", e);
        }
    }

    @Override
    public void stop() {
        if (subscription != null) {
            subscription.dispose();
            subscription = null;
        }
    }

    @Override
    public boolean isRunning() {
        return subscription != null;
    }

    private Map<String, Object> consumerProperties() {
        // Group id único: toda instância precisa receber todos os eventos, e não dividi-los
        String groupId = String.join("-", properties.getKafka().getGroupId(), properties.getApplication(),
                UUID.randomUUID().toString());
        return Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, properties.getKafka().getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, groupId,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, OFFSET_RESET);
    }
}
