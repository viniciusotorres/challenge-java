package com.acme.config_contract;

/** Constantes do contrato entre a API e o SDK. */
public final class ConfigEventContract {

    public static final String DEFAULT_TOPIC = "config-changes";
    public static final String KEY_SEPARATOR = ":";

    public static final String ACTION_CREATE = "CREATE";
    public static final String ACTION_UPDATE = "UPDATE";
    public static final String ACTION_DELETE = "DELETE";

    private ConfigEventContract() {
    }
}
