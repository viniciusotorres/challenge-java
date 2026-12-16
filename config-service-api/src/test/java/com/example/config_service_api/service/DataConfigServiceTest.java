package com.example.config_service_api.service;

import com.acme.config_contract.ConfigChangeEvent;
import com.acme.config_contract.ConfigEventContract;
import com.example.config_service_api.dto.DataConfigCreateDto;
import com.example.config_service_api.entity.DataEntity;
import com.example.config_service_api.entity.EnvironmentEntity;
import com.example.config_service_api.entity.HistoryConfigEntity;
import com.example.config_service_api.entity.NamespaceEntity;
import com.example.config_service_api.repository.DataRepository;
import com.example.config_service_api.repository.EnvironmentRepository;
import com.example.config_service_api.repository.HistoryConfigRepository;
import com.example.config_service_api.utils.CustomCacheManager;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DataConfigServiceTest {

    private static final String NAMESPACE = "loja";
    private static final String ENVIRONMENT = "dev";
    private static final String KEY = "timeout";

    @Mock DataRepository dataRepository;
    @Mock EnvironmentRepository environmentRepository;
    @Mock HistoryConfigRepository historyConfigRepository;
    @Mock ConfigEventProducer configEventProducer;
    @Mock CustomCacheManager customCacheManager;
    @Mock StringRedisTemplate stringRedisTemplate;
    @InjectMocks DataConfigService service;

    private final EnvironmentEntity environment = EnvironmentEntity.builder()
            .id(UUID.randomUUID())
            .name(ENVIRONMENT)
            .namespace(NamespaceEntity.builder().id(UUID.randomUUID()).name(NAMESPACE).build())
            .build();

    private DataEntity stored(String value) {
        return DataEntity.builder().id(UUID.randomUUID()).key(KEY).value(value).environment(environment).build();
    }

    private void given(DataEntity entity) {
        when(dataRepository.findByKeyAndEnvironmentNamespaceNameAndEnvironmentName(KEY, NAMESPACE, ENVIRONMENT))
                .thenReturn(Optional.of(entity));
    }

    private ConfigChangeEvent publishedEvent() {
        ArgumentCaptor<ConfigChangeEvent> event = ArgumentCaptor.forClass(ConfigChangeEvent.class);
        verify(configEventProducer).sendConfigChange(event.capture());
        return event.getValue();
    }

    @Test
    void createSavesAndPublishesEventWithNamespaceAndEnvironment() {
        when(environmentRepository.findById(environment.getId())).thenReturn(Optional.of(environment));

        var response = service.createDataConfig(new DataConfigCreateDto(KEY, "30", environment.getId()));

        assertThat(response.statusCode()).isEqualTo(201);
        verify(dataRepository).save(any(DataEntity.class));
        ConfigChangeEvent event = publishedEvent();
        assertThat(event.action()).isEqualTo(ConfigEventContract.ACTION_CREATE);
        assertThat(event.namespace()).isEqualTo(NAMESPACE);
        assertThat(event.environment()).isEqualTo(ENVIRONMENT);
        assertThat(event.value()).isEqualTo("30");
    }

    @Test
    void createRejectsDuplicatedKey() {
        when(environmentRepository.findById(environment.getId())).thenReturn(Optional.of(environment));
        when(dataRepository.existsByKeyAndEnvironmentId(KEY, environment.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.createDataConfig(new DataConfigCreateDto(KEY, "30", environment.getId())))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(dataRepository, never()).save(any());
    }

    @Test
    void updateSavesHistoryAndPublishesNewValue() {
        given(stored("30"));

        service.updateDataConfig(NAMESPACE, ENVIRONMENT, KEY, "60");

        ArgumentCaptor<HistoryConfigEntity> history = ArgumentCaptor.forClass(HistoryConfigEntity.class);
        verify(historyConfigRepository).save(history.capture());
        assertThat(history.getValue().getOldValue()).isEqualTo("30");
        assertThat(history.getValue().getNewValue()).isEqualTo("60");
        assertThat(publishedEvent().value()).isEqualTo("60");
    }

    @Test
    void updateWithSameValueDoesNothing() {
        given(stored("30"));

        var response = service.updateDataConfig(NAMESPACE, ENVIRONMENT, KEY, "30");

        assertThat(response.statusCode()).isEqualTo(304);
        verify(configEventProducer, never()).sendConfigChange(any());
    }

    @Test
    void deletePublishesEventWithoutValue() {
        DataEntity entity = stored("30");
        given(entity);

        service.deleteDataConfig(NAMESPACE, ENVIRONMENT, KEY);

        verify(dataRepository).delete(entity);
        ConfigChangeEvent event = publishedEvent();
        assertThat(event.action()).isEqualTo(ConfigEventContract.ACTION_DELETE);
        assertThat(event.value()).isNull();
    }

    @Test
    void missingConfigIsReportedAsNotFound() {
        when(dataRepository.findByKeyAndEnvironmentNamespaceNameAndEnvironmentName(KEY, NAMESPACE, ENVIRONMENT))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getDataConfig(NAMESPACE, ENVIRONMENT, KEY))
                .isInstanceOf(EntityNotFoundException.class);
    }
}
