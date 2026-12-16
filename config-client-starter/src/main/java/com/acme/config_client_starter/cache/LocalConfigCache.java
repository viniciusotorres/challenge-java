package com.acme.config_client_starter.cache;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cache em memória. Uma entrada vencida não é apagada: ela deixa de ser "fresca", mas
 * continua disponível como último valor conhecido para quando a API estiver fora do ar.
 */
public class LocalConfigCache {

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final Duration ttl;
    private final Clock clock;

    public LocalConfigCache(Duration ttl, Clock clock) {
        this.ttl = ttl;
        this.clock = clock;
    }

    /** Valor ainda dentro do prazo. */
    public Optional<String> getFresh(String key) {
        return Optional.ofNullable(entries.get(key))
                .filter(entry -> clock.instant().isBefore(entry.expiresAt()))
                .map(Entry::value);
    }

    /** Último valor recebido, mesmo vencido. */
    public Optional<String> getLastKnown(String key) {
        return Optional.ofNullable(entries.get(key)).map(Entry::value);
    }

    public void put(String key, String value) {
        entries.put(key, new Entry(value, clock.instant().plus(ttl)));
    }

    public void evict(String key) {
        entries.remove(key);
    }

    public List<String> keysStartingWith(String prefix) {
        return entries.keySet().stream().filter(key -> key.startsWith(prefix)).toList();
    }

    private record Entry(String value, Instant expiresAt) {
    }
}
