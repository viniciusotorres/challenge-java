package com.example.config_service_api.config;

import com.acme.config_contract.ConfigChangeEvent;
import com.acme.config_contract.ConfigEventContract;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.kafka.config.TopicBuilder;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class KafkaProducerConfig {

    private static final int TOPIC_PARTITIONS = 1;
    private static final int TOPIC_REPLICAS = 1;

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    @Value("${kafka.producer.retries:3}")
    private Integer retries;

    @Value("${kafka.producer.batch-size:16384}")
    private Integer batchSize;

    @Value("${kafka.producer.linger-ms:1}")
    private Integer lingerMs;

    @Value("${kafka.producer.buffer-memory:33554432}")
    private Long bufferMemory;

    @Value("${kafka.topic.config-changes:" + ConfigEventContract.DEFAULT_TOPIC + "}")
    private String topicName;

    @Bean
    public ProducerFactory<String, ConfigChangeEvent> producerFactory() {
        Map<String, Object> configProps = new HashMap<>();

        configProps.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        configProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        configProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);

        // Configurações de performance
        configProps.put(ProducerConfig.RETRIES_CONFIG, retries);
        configProps.put(ProducerConfig.BATCH_SIZE_CONFIG, batchSize);
        configProps.put(ProducerConfig.LINGER_MS_CONFIG, lingerMs);
        configProps.put(ProducerConfig.BUFFER_MEMORY_CONFIG, bufferMemory);

        // Configurações de confiabilidade
        configProps.put(ProducerConfig.ACKS_CONFIG, "all");
        configProps.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        configProps.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "snappy");
        configProps.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 30000);
        configProps.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 120000);

        // O consumidor conhece o tipo pelo contrato, não por cabeçalho com nome de classe Java
        configProps.put(JsonSerializer.ADD_TYPE_INFO_HEADERS, false);

        return new DefaultKafkaProducerFactory<>(configProps);
    }

    @Bean
    public KafkaTemplate<String, ConfigChangeEvent> kafkaTemplate() {
       return new KafkaTemplate<>(producerFactory());
    }

    /** Cria o tópico na subida da API, antes que qualquer SDK tente assiná-lo. */
    @Bean
    public NewTopic configChangesTopic() {
        return TopicBuilder.name(topicName).partitions(TOPIC_PARTITIONS).replicas(TOPIC_REPLICAS).build();
    }

    public String getTopicName() {
        return topicName;
    }
}