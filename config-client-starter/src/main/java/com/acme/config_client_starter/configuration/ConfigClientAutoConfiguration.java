package com.acme.config_client_starter.configuration;

import com.acme.config_client_starter.cache.LocalConfigCache;
import com.acme.config_client_starter.client.ConfigServerClient;
import com.acme.config_client_starter.consumer.KafkaConfigConsumer;
import com.acme.config_client_starter.processor.ConfigValuePostProcessor;
import com.acme.config_client_starter.service.ConfigService;
import com.acme.config_client_starter.sync.ConfigSyncScheduler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;

import java.time.Clock;

/**
 * Liga o SDK na aplicação cliente. O Spring Boot encontra esta classe pelo arquivo
 * META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports.
 */
@AutoConfiguration
@EnableConfigurationProperties(ConfigClientProperties.class)
@ConditionalOnProperty(prefix = ConfigClientProperties.PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
public class ConfigClientAutoConfiguration {

    private static final String KAFKA_PREFIX = ConfigClientProperties.PREFIX + ".kafka";
    private static final String SYNC_PREFIX = ConfigClientProperties.PREFIX + ".sync";

    @Bean
    @ConditionalOnMissingBean
    public LocalConfigCache localConfigCache(ConfigClientProperties properties) {
        return new LocalConfigCache(properties.getCache().getTtl(), Clock.systemUTC());
    }

    @Bean
    @ConditionalOnMissingBean
    public ConfigServerClient configServerClient(ConfigClientProperties properties) {
        return new ConfigServerClient(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public ConfigService configService(LocalConfigCache cache,
                                       ConfigServerClient serverClient,
                                       ConfigClientProperties properties,
                                       ApplicationEventPublisher eventPublisher) {
        return new ConfigService(cache, serverClient, properties, eventPublisher);
    }

    /** Estático e com ObjectProvider: um BeanPostProcessor não pode forçar a criação antecipada de outros beans. */
    @Bean
    @ConditionalOnMissingBean
    public static ConfigValuePostProcessor configValuePostProcessor(ObjectProvider<ConfigService> configService,
                                                                    ObjectProvider<ConfigClientProperties> properties) {
        return new ConfigValuePostProcessor(configService, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = KAFKA_PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
    public KafkaConfigConsumer kafkaConfigConsumer(ConfigService configService, ConfigClientProperties properties) {
        return new KafkaConfigConsumer(configService, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = SYNC_PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
    public ConfigSyncScheduler configSyncScheduler(ConfigService configService, ConfigClientProperties properties) {
        return new ConfigSyncScheduler(configService, properties.getSync().getCron());
    }

    /** Recupera mudanças feitas enquanto a aplicação ainda estava subindo. */
    @Bean
    @ConditionalOnProperty(prefix = SYNC_PREFIX, name = "on-startup", havingValue = "true", matchIfMissing = true)
    public ApplicationListener<ApplicationReadyEvent> configStartupSync(ConfigService configService) {
        return event -> configService.syncAll();
    }
}
