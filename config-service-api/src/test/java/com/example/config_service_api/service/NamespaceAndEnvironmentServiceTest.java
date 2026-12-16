package com.example.config_service_api.service;

import com.example.config_service_api.dto.EnvironmentCreateDto;
import com.example.config_service_api.dto.NamespaceCreateDto;
import com.example.config_service_api.entity.EnvironmentEntity;
import com.example.config_service_api.entity.NamespaceEntity;
import com.example.config_service_api.repository.EnvironmentRepository;
import com.example.config_service_api.repository.NamespaceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NamespaceAndEnvironmentServiceTest {

    @Mock NamespaceRepository namespaceRepository;
    @Mock EnvironmentRepository environmentRepository;
    @InjectMocks NamespaceService namespaceService;
    @InjectMocks EnvironmentService environmentService;

    private final NamespaceEntity namespace = NamespaceEntity.builder().id(UUID.randomUUID()).name("loja").build();

    @Test
    void createsNamespace() {
        var response = namespaceService.createNamespace(new NamespaceCreateDto("loja"));

        assertThat(response.statusCode()).isEqualTo(201);
        verify(namespaceRepository).save(any(NamespaceEntity.class));
    }

    @Test
    void rejectsDuplicatedNamespace() {
        when(namespaceRepository.existsByName("loja")).thenReturn(true);

        assertThatThrownBy(() -> namespaceService.createNamespace(new NamespaceCreateDto("loja")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void doesNotDeleteNamespaceWithEnvironments() {
        when(namespaceRepository.findById(namespace.getId())).thenReturn(Optional.of(namespace));
        when(environmentRepository.existsByNamespaceId(namespace.getId())).thenReturn(true);

        assertThatThrownBy(() -> namespaceService.deleteNamespace(namespace.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(namespaceRepository, never()).delete(any());
    }

    @Test
    void environmentNameIsUniqueOnlyInsideItsNamespace() {
        when(namespaceRepository.findById(namespace.getId())).thenReturn(Optional.of(namespace));
        when(environmentRepository.existsByNameAndNamespaceId("dev", namespace.getId())).thenReturn(false);

        var response = environmentService.createEnvironment(new EnvironmentCreateDto("dev", namespace.getId()));

        assertThat(response.statusCode()).isEqualTo(201);
        verify(environmentRepository).save(any(EnvironmentEntity.class));
    }

    @Test
    void rejectsDuplicatedEnvironmentInSameNamespace() {
        when(namespaceRepository.findById(namespace.getId())).thenReturn(Optional.of(namespace));
        when(environmentRepository.existsByNameAndNamespaceId("dev", namespace.getId())).thenReturn(true);

        assertThatThrownBy(() -> environmentService.createEnvironment(new EnvironmentCreateDto("dev", namespace.getId())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
