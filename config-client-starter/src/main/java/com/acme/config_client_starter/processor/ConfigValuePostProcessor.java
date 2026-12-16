package com.acme.config_client_starter.processor;

import com.acme.config_client_starter.annotation.ConfigValue;
import com.acme.config_client_starter.configuration.ConfigClientProperties;
import com.acme.config_client_starter.event.ConfigUpdateEvent;
import com.acme.config_client_starter.service.ConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.event.EventListener;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Preenche os campos com {@link ConfigValue} e os atualiza quando a configuração muda.
 * Age antes da inicialização do bean, quando ele ainda não foi envolvido por um proxy.
 */
public class ConfigValuePostProcessor implements BeanPostProcessor {

    private static final Logger logger = LoggerFactory.getLogger(ConfigValuePostProcessor.class);

    private final ObjectProvider<ConfigService> configService;
    private final ObjectProvider<ConfigClientProperties> properties;
    private final Map<String, List<Target>> targets = new ConcurrentHashMap<>();

    public ConfigValuePostProcessor(ObjectProvider<ConfigService> configService,
                                    ObjectProvider<ConfigClientProperties> properties) {
        this.configService = configService;
        this.properties = properties;
    }

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) {
        ReflectionUtils.doWithFields(bean.getClass(),
                field -> inject(bean, beanName, field),
                field -> field.isAnnotationPresent(ConfigValue.class));
        return bean;
    }

    private void inject(Object bean, String beanName, Field field) {
        ConfigValue annotation = field.getAnnotation(ConfigValue.class);
        ConfigClientProperties client = properties.getObject();
        String namespace = StringUtils.hasText(annotation.application()) ? annotation.application() : client.getApplication();
        String environment = StringUtils.hasText(annotation.profile()) ? annotation.profile() : client.getProfile();
        ReflectionUtils.makeAccessible(field);

        Object value = configService.getObject()
                .getValue(namespace, environment, annotation.value(), field.getType())
                .map(Object.class::cast)
                .orElseGet(() -> defaultValue(annotation, field));

        if (value != null) {
            ReflectionUtils.setField(field, bean, value);
        } else if (annotation.required()) {
            throw new IllegalStateException(String.format(
                    "Configuração obrigatória '%s' não encontrada para o campo %s.%s",
                    annotation.value(), beanName, field.getName()));
        }

        // Registra mesmo sem valor: a configuração pode ser criada depois
        if (annotation.autoRefresh()) {
            String key = ConfigService.fullKey(namespace, environment, annotation.value());
            targets.computeIfAbsent(key, unused -> new CopyOnWriteArrayList<>())
                    .add(new Target(bean, field, annotation, beanName));
        }
    }

    @EventListener
    public void handleConfigUpdate(ConfigUpdateEvent event) {
        String key = ConfigService.fullKey(event.getApplication(), event.getProfile(), event.getConfigKey());
        for (Target target : targets.getOrDefault(key, List.of())) {
            try {
                Object value = event.getNewValue() == null
                        ? defaultValue(target.annotation(), target.field())
                        : configService.getObject().convertValue(event.getNewValue(), target.field().getType());
                // Um campo primitivo não aceita null: mantém o valor anterior
                if (value != null || !target.field().getType().isPrimitive()) {
                    ReflectionUtils.setField(target.field(), target.bean(), value);
                    logger.info("Campo {}.{} atualizado", target.beanName(), target.field().getName());
                }
            } catch (RuntimeException e) {
                logger.error("Valor incompatível para {}.{}; mantendo o anterior",
                        target.beanName(), target.field().getName(), e);
            }
        }
    }

    private Object defaultValue(ConfigValue annotation, Field field) {
        return StringUtils.hasText(annotation.defaultValue())
                ? configService.getObject().convertValue(annotation.defaultValue(), field.getType())
                : null;
    }

    private record Target(Object bean, Field field, ConfigValue annotation, String beanName) {
    }
}
