package com.acme.config_client_starter.client;

/** A API não respondeu como esperado. Diferente de "a configuração não existe". */
public class ConfigServerUnavailableException extends RuntimeException {

    public ConfigServerUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
