package com.acme.config_contract;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.UUID;

/**
 * Evento publicado pela API e consumido pelo SDK. É a única definição do formato:
 * se um campo mudar aqui, os dois lados mudam juntos.
 *
 * <p>{@code value} é nulo quando a ação é {@link ConfigEventContract#ACTION_DELETE}.
 * Campos desconhecidos são ignorados para que uma API mais nova não quebre um SDK antigo.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ConfigChangeEvent(
        String action,
        UUID configId,
        String namespace,
        String environment,
        String key,
        String value,
        Instant timestamp,
        String changedBy
) {

    /** Chave da mensagem no Kafka: mudanças da mesma configuração ficam na mesma partição, em ordem. */
    public String eventKey() {
        return namespace + ConfigEventContract.KEY_SEPARATOR + environment + ConfigEventContract.KEY_SEPARATOR + key;
    }
}
