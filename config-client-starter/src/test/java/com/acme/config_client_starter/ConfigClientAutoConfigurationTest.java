package com.acme.config_client_starter;

import com.acme.config_client_starter.annotation.ConfigValue;
import com.acme.config_client_starter.configuration.ConfigClientAutoConfiguration;
import com.acme.config_client_starter.service.ConfigService;
import com.acme.config_client_starter.sync.ConfigSyncScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

class ConfigClientAutoConfigurationTest {

    private static final String EVERY_SECOND = "* * * * * ?";

    /** API inacessível de propósito: a aplicação precisa subir com os valores padrão. */
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ConfigClientAutoConfiguration.class))
            .withPropertyValues(
                    "acme.config.client.application=loja",
                    "acme.config.client.profile=dev",
                    "acme.config.client.server.base-url=http://localhost:1",
                    "acme.config.client.resilience.retry-delay=10ms",
                    "acme.config.client.kafka.enabled=false",
                    "acme.config.client.sync.enabled=false");

    static class Sample {
        @ConfigValue(value = "timeout", defaultValue = "10")
        int timeout;

        @ConfigValue(value = "banner", required = false)
        String banner;
    }

    @Test
    void springBootFindsTheStarter() {
        assertThat(ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader()))
                .contains(ConfigClientAutoConfiguration.class.getName());
    }

    @Test
    void injectsDefaultsAndRefreshesFieldsWithoutRestart() {
        runner.withBean(Sample.class).run(context -> {
            Sample sample = context.getBean(Sample.class);
            ConfigService service = context.getBean(ConfigService.class);
            assertThat(sample.timeout).isEqualTo(10);
            assertThat(sample.banner).isNull();

            service.applyChange("loja", "dev", "timeout", "60");
            service.applyChange("loja", "dev", "banner", "promo");
            assertThat(sample.timeout).isEqualTo(60);
            assertThat(sample.banner).isEqualTo("promo");

            service.applyChange("loja", "dev", "timeout", "abc");
            assertThat(sample.timeout).isEqualTo(60);

            service.applyChange("loja", "dev", "timeout", null);
            assertThat(sample.timeout).isEqualTo(10);
        });
    }

    @Test
    void quartzRunsThePeriodicSync() {
        ConfigService service = mock(ConfigService.class);
        ConfigSyncScheduler scheduler = new ConfigSyncScheduler(service, EVERY_SECOND);
        try {
            scheduler.start();
            verify(service, timeout(3000).atLeastOnce()).syncAll();
        } finally {
            scheduler.stop();
        }
    }
}
