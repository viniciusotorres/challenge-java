package com.acme.config_client_starter.client;

import com.acme.config_client_starter.configuration.ConfigClientProperties;
import com.acme.config_client_starter.dto.ApiResponseDto;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.util.retry.Retry;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Chamadas de leitura à API de configuração. */
public class ConfigServerClient {

    private static final String CONFIG_PATH = "/data-config/{namespace}/{environment}/configs/{key}";
    private static final String LIST_PATH = "/data-config/{namespace}/{environment}/configs?page={page}&size={size}";
    private static final int PAGE_SIZE = 100;
    /** Marca das respostas de erro da própria API; um 404 de outro servidor não a tem. */
    private static final String API_ERROR_MARKER = "\"success\":false";

    private final WebClient webClient;
    private final ConfigClientProperties properties;

    public ConfigServerClient(ConfigClientProperties properties) {
        this.properties = properties;
        ConfigClientProperties.Server server = properties.getServer();
        WebClient.Builder builder = WebClient.builder().baseUrl(server.getBaseUrl());
        if (StringUtils.hasText(server.getUsername()) && StringUtils.hasText(server.getPassword())) {
            builder.defaultHeaders(headers -> headers.setBasicAuth(server.getUsername(), server.getPassword()));
        }
        this.webClient = builder.build();
    }

    /**
     * @return o valor, ou vazio se a API responder que a configuração não existe
     * @throws ConfigServerUnavailableException se não for possível saber
     */
    public Optional<String> fetchValue(String namespace, String environment, String key) {
        return get(CONFIG_PATH, namespace, environment, key)
                .map(data -> (String) data.get("value"));
    }

    /** Todas as configurações do environment, percorrendo as páginas. */
    @SuppressWarnings("unchecked")
    public Map<String, String> fetchAll(String namespace, String environment) {
        Map<String, String> values = new HashMap<>();
        int page = 0;
        boolean last = false;
        while (!last) {
            Optional<Map<String, Object>> data = get(LIST_PATH, namespace, environment, page++, PAGE_SIZE);
            if (data.isEmpty()) {
                break;
            }
            for (Map<String, Object> item : (List<Map<String, Object>>) data.get().get("content")) {
                values.put((String) item.get("key"), (String) item.get("value"));
            }
            last = !Boolean.FALSE.equals(data.get().get("last"));
        }
        return values;
    }

    @SuppressWarnings("unchecked")
    private Optional<Map<String, Object>> get(String path, Object... variables) {
        try {
            ApiResponseDto response = webClient.get()
                    .uri(path, variables)
                    .retrieve()
                    .bodyToMono(ApiResponseDto.class)
                    .timeout(properties.getServer().getTimeout())
                    // Erro 4xx não melhora repetindo; falha de rede e 5xx podem melhorar
                    .retryWhen(Retry.backoff(properties.getResilience().getMaxRetries(),
                                    properties.getResilience().getRetryDelay())
                            .filter(error -> !(error instanceof WebClientResponseException http
                                    && http.getStatusCode().is4xxClientError())))
                    .block();
            if (response == null || response.data() == null) {
                throw new ConfigServerUnavailableException("Resposta sem dados", null);
            }
            return Optional.of((Map<String, Object>) response.data());
        } catch (WebClientResponseException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND && e.getResponseBodyAsString().contains(API_ERROR_MARKER)) {
                return Optional.empty();
            }
            throw new ConfigServerUnavailableException("API respondeu " + e.getStatusCode(), e);
        } catch (ConfigServerUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ConfigServerUnavailableException("Não foi possível consultar a API", e);
        }
    }
}
