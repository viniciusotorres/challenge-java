package com.acme.config_client_starter.configuration;

import com.acme.config_contract.ConfigEventContract;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Propriedades do SDK. "application" corresponde ao namespace da API e "profile" ao environment.
 */
@ConfigurationProperties(prefix = ConfigClientProperties.PREFIX)
@Validated
public class ConfigClientProperties {

    public static final String PREFIX = "acme.config.client";

    private static final String DEFAULT_PROFILE = "default";
    private static final String DEFAULT_BASE_URL = "http://localhost:8080";
    private static final String DEFAULT_BOOTSTRAP_SERVERS = "localhost:9092";
    private static final String DEFAULT_GROUP_ID = "config-client";
    private static final String DEFAULT_SYNC_CRON = "0 */5 * * * ?";
    private static final Duration DEFAULT_HTTP_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration DEFAULT_CACHE_TTL = Duration.ofHours(1);
    private static final Duration DEFAULT_RETRY_DELAY = Duration.ofMillis(200);
    private static final int DEFAULT_MAX_RETRIES = 2;

    /** Habilita o SDK. */
    private boolean enabled = true;

    /** Namespace das configurações desta aplicação. */
    @NotBlank
    private String application;

    /** Environment (dev, prod...). */
    private String profile = DEFAULT_PROFILE;

    @Valid
    @NotNull
    private Server server = new Server();

    @Valid
    @NotNull
    private Kafka kafka = new Kafka();

    @NotNull
    private Cache cache = new Cache();

    @Valid
    @NotNull
    private Sync sync = new Sync();

    @NotNull
    private Resilience resilience = new Resilience();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getApplication() { return application; }
    public void setApplication(String application) { this.application = application; }

    public String getProfile() { return profile; }
    public void setProfile(String profile) { this.profile = profile; }

    public Server getServer() { return server; }
    public void setServer(Server server) { this.server = server; }

    public Kafka getKafka() { return kafka; }
    public void setKafka(Kafka kafka) { this.kafka = kafka; }

    public Cache getCache() { return cache; }
    public void setCache(Cache cache) { this.cache = cache; }

    public Sync getSync() { return sync; }
    public void setSync(Sync sync) { this.sync = sync; }

    public Resilience getResilience() { return resilience; }
    public void setResilience(Resilience resilience) { this.resilience = resilience; }

    /** Acesso à API de configuração. */
    public static class Server {

        @NotBlank
        private String baseUrl = DEFAULT_BASE_URL;

        private Duration timeout = DEFAULT_HTTP_TIMEOUT;

        /** Usuário somente leitura da API. Sem valor padrão. */
        private String username;

        private String password;

        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }

        public Duration getTimeout() { return timeout; }
        public void setTimeout(Duration timeout) { this.timeout = timeout; }

        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }

        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
    }

    public static class Kafka {

        private boolean enabled = true;

        @NotBlank
        private String bootstrapServers = DEFAULT_BOOTSTRAP_SERVERS;

        @NotBlank
        private String topic = ConfigEventContract.DEFAULT_TOPIC;

        /** Prefixo do group id; cada instância recebe um sufixo próprio. */
        @NotBlank
        private String groupId = DEFAULT_GROUP_ID;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }

        public String getBootstrapServers() { return bootstrapServers; }
        public void setBootstrapServers(String bootstrapServers) { this.bootstrapServers = bootstrapServers; }

        public String getTopic() { return topic; }
        public void setTopic(String topic) { this.topic = topic; }

        public String getGroupId() { return groupId; }
        public void setGroupId(String groupId) { this.groupId = groupId; }
    }

    public static class Cache {

        /** Depois deste prazo o SDK consulta a API de novo; se ela não responder, usa o último valor. */
        private Duration ttl = DEFAULT_CACHE_TTL;

        public Duration getTtl() { return ttl; }
        public void setTtl(Duration ttl) { this.ttl = ttl; }
    }

    public static class Sync {

        private boolean enabled = true;

        @NotBlank
        private String cron = DEFAULT_SYNC_CRON;

        private boolean onStartup = true;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }

        public String getCron() { return cron; }
        public void setCron(String cron) { this.cron = cron; }

        public boolean isOnStartup() { return onStartup; }
        public void setOnStartup(boolean onStartup) { this.onStartup = onStartup; }
    }

    public static class Resilience {

        private int maxRetries = DEFAULT_MAX_RETRIES;

        private Duration retryDelay = DEFAULT_RETRY_DELAY;

        public int getMaxRetries() { return maxRetries; }
        public void setMaxRetries(int maxRetries) { this.maxRetries = maxRetries; }

        public Duration getRetryDelay() { return retryDelay; }
        public void setRetryDelay(Duration retryDelay) { this.retryDelay = retryDelay; }
    }
}
