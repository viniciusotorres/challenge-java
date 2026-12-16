package com.acme.config_client_starter;

import com.acme.config_client_starter.cache.LocalConfigCache;
import com.acme.config_client_starter.client.ConfigServerClient;
import com.acme.config_client_starter.client.ConfigServerUnavailableException;
import com.acme.config_client_starter.configuration.ConfigClientProperties;
import com.acme.config_client_starter.event.ConfigUpdateEvent;
import com.acme.config_client_starter.service.ConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConfigServiceTest {

    private static final Duration TTL = Duration.ofMinutes(1);

    @Mock ConfigServerClient server;
    @Mock ApplicationEventPublisher publisher;

    private final MutableClock clock = new MutableClock();
    private ConfigService service;

    @BeforeEach
    void setUp() {
        ConfigClientProperties properties = new ConfigClientProperties();
        properties.setApplication("loja");
        properties.setProfile("dev");
        service = new ConfigService(new LocalConfigCache(TTL, clock), server, properties, publisher);
    }

    private void serverHas(String value) {
        when(server.fetchValue("loja", "dev", "timeout")).thenReturn(Optional.ofNullable(value));
    }

    private ConfigServerUnavailableException offline() {
        return new ConfigServerUnavailableException("fora do ar", null);
    }

    @Test
    void readsFromServerOnceAndThenFromCache() {
        serverHas("30");

        assertThat(service.getValue("timeout", Integer.class)).contains(30);
        assertThat(service.getValue("timeout", Integer.class)).contains(30);

        verify(server, times(1)).fetchValue("loja", "dev", "timeout");
    }

    @Test
    void keepsAnsweringWithLastKnownValueWhenApiIsDown() {
        serverHas("30");
        service.getValue("timeout", Integer.class);
        clock.advance(TTL.multipliedBy(2));
        when(server.fetchValue("loja", "dev", "timeout")).thenThrow(offline());

        assertThat(service.getValue("timeout", Integer.class)).contains(30);
    }

    @Test
    void forgetsValueWhenApiSaysItNoLongerExists() {
        serverHas("30");
        service.getValue("timeout", Integer.class);
        clock.advance(TTL.multipliedBy(2));
        serverHas(null);

        assertThat(service.getValue("timeout", Integer.class)).isEmpty();
    }

    @Test
    void publishesEventOnlyWhenValueChanges() {
        service.applyChange("loja", "dev", "timeout", "30");
        service.applyChange("loja", "dev", "timeout", "30");

        verify(publisher, times(1)).publishEvent(any(ConfigUpdateEvent.class));
    }

    @Test
    void syncAppliesChangesAndDeletionsMissedByKafka() {
        service.applyChange("loja", "dev", "removida", "x");
        when(server.fetchAll("loja", "dev")).thenReturn(Map.of("timeout", "60"));

        service.syncAll();

        ArgumentCaptor<ConfigUpdateEvent> events = ArgumentCaptor.forClass(ConfigUpdateEvent.class);
        verify(publisher, times(3)).publishEvent(events.capture());
        assertThat(events.getAllValues())
                .extracting(ConfigUpdateEvent::getConfigKey, ConfigUpdateEvent::getNewValue)
                .contains(org.assertj.core.groups.Tuple.tuple("timeout", "60"),
                        org.assertj.core.groups.Tuple.tuple("removida", null));
    }

    @Test
    void syncKeepsValuesWhenApiIsDown() {
        service.applyChange("loja", "dev", "timeout", "30");
        when(server.fetchAll("loja", "dev")).thenThrow(offline());

        service.syncAll();

        assertThat(service.getValue("timeout", String.class)).contains("30");
        verify(server, never()).fetchValue(any(), any(), any());
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
