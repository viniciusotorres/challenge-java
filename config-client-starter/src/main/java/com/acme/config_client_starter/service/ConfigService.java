package com.acme.config_client_starter.service;

import com.acme.config_client_starter.cache.LocalConfigCache;
import com.acme.config_client_starter.client.ConfigServerClient;
import com.acme.config_client_starter.client.ConfigServerUnavailableException;
import com.acme.config_client_starter.configuration.ConfigClientProperties;
import com.acme.config_client_starter.event.ConfigUpdateEvent;
import com.acme.config_contract.ConfigEventContract;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ponto central do SDK: lê do cache, busca na API e aplica as mudanças recebidas.
 * Os valores são guardados como texto e convertidos para o tipo pedido na leitura.
 * Os logs nunca mostram valores, porque configurações podem ser sensíveis.
 */
public class ConfigService {

    private static final Logger logger = LoggerFactory.getLogger(ConfigService.class);

    private final LocalConfigCache cache;
    private final ConfigServerClient serverClient;
    private final ConfigClientProperties properties;
    private final ApplicationEventPublisher eventPublisher;
    /** Pares namespace/environment que esta aplicação usa. */
    private final Set<Scope> scopes = ConcurrentHashMap.newKeySet();

    public ConfigService(LocalConfigCache cache,
                         ConfigServerClient serverClient,
                         ConfigClientProperties properties,
                         ApplicationEventPublisher eventPublisher) {
        this.cache = cache;
        this.serverClient = serverClient;
        this.properties = properties;
        this.eventPublisher = eventPublisher;
        scopes.add(new Scope(properties.getApplication(), properties.getProfile()));
    }

    public <T> Optional<T> getValue(String key, Class<T> type) {
        return getValue(properties.getApplication(), properties.getProfile(), key, type);
    }

    /**
     * Ordem de busca: cache dentro do prazo, depois a API, e por último o valor antigo do
     * cache caso a API esteja fora do ar.
     */
    public <T> Optional<T> getValue(String namespace, String environment, String key, Class<T> type) {
        scopes.add(new Scope(namespace, environment));
        String fullKey = fullKey(namespace, environment, key);

        Optional<String> value = cache.getFresh(fullKey);
        if (value.isEmpty()) {
            try {
                value = serverClient.fetchValue(namespace, environment, key);
                value.ifPresentOrElse(found -> cache.put(fullKey, found), () -> cache.evict(fullKey));
            } catch (ConfigServerUnavailableException e) {
                logger.warn("API indisponível ao ler {}: {}", fullKey, e.getMessage());
                value = cache.getLastKnown(fullKey);
            }
        }
        return value.map(text -> convertValue(text, type));
    }

    public boolean isWatched(String namespace, String environment) {
        return scopes.contains(new Scope(namespace, environment));
    }

    /**
     * Aplica uma mudança e avisa a aplicação se o valor for diferente do que ela tinha.
     *
     * @param newValue novo valor, ou null quando a configuração foi excluída
     */
    public synchronized void applyChange(String namespace, String environment, String key, String newValue) {
        String fullKey = fullKey(namespace, environment, key);
        String oldValue = cache.getLastKnown(fullKey).orElse(null);

        if (newValue == null) {
            cache.evict(fullKey);
        } else {
            cache.put(fullKey, newValue);
        }
        if (Objects.equals(oldValue, newValue)) {
            return;
        }
        eventPublisher.publishEvent(new ConfigUpdateEvent(this, namespace, environment, key, oldValue, newValue));
        logger.info("Configuração atualizada: {}", fullKey);
    }

    /**
     * Compara o que a API tem com o que está em memória. Cobre eventos do Kafka perdidos.
     * Se a API estiver fora do ar, nada muda.
     */
    public synchronized void syncAll() {
        for (Scope scope : scopes) {
            Map<String, String> current;
            try {
                current = serverClient.fetchAll(scope.namespace(), scope.environment());
            } catch (ConfigServerUnavailableException e) {
                logger.warn("Sincronização adiada, API indisponível: {}", e.getMessage());
                return;
            }
            current.forEach((key, value) -> applyChange(scope.namespace(), scope.environment(), key, value));

            // O que está em memória e sumiu da API foi excluído
            String prefix = fullKey(scope.namespace(), scope.environment(), "");
            cache.keysStartingWith(prefix).stream()
                    .map(fullKey -> fullKey.substring(prefix.length()))
                    .filter(key -> !current.containsKey(key))
                    .forEach(key -> applyChange(scope.namespace(), scope.environment(), key, null));
        }
    }

    public <T> T convertValue(Object value, Class<T> targetType) {
        return ApplicationConversionService.getSharedInstance().convert(value, targetType);
    }

    public static String fullKey(String namespace, String environment, String key) {
        return String.join(ConfigEventContract.KEY_SEPARATOR, namespace, environment, key);
    }

    private record Scope(String namespace, String environment) {
    }
}
