package com.acme.demo;

import com.acme.config_client_starter.annotation.ConfigValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mostra os valores que o SDK mantém nos campos. Eles são volatile porque são escritos
 * pela thread que recebe o evento e lidos pelas threads das requisições.
 */
@RestController
public class DemoController {

    private static final String GREETING_KEY = "demo.greeting";
    private static final String MAX_ITEMS_KEY = "demo.max-items";
    private static final String NEW_CHECKOUT_KEY = "demo.new-checkout";
    private static final String DEFAULT_GREETING = "Olá (valor padrão)";
    private static final String DEFAULT_MAX_ITEMS = "10";
    private static final String DEFAULT_NEW_CHECKOUT = "false";

    @ConfigValue(value = GREETING_KEY, defaultValue = DEFAULT_GREETING)
    private volatile String greeting;

    @ConfigValue(value = MAX_ITEMS_KEY, defaultValue = DEFAULT_MAX_ITEMS)
    private volatile int maxItems;

    @ConfigValue(value = NEW_CHECKOUT_KEY, defaultValue = DEFAULT_NEW_CHECKOUT)
    private volatile boolean newCheckout;

    @GetMapping("/demo")
    public DemoResponse demo() {
        return new DemoResponse(greeting, maxItems, newCheckout);
    }

    public record DemoResponse(String greeting, int maxItems, boolean newCheckout) {
    }
}
