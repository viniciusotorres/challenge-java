package com.example.config_service_api.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String ROLE_ADMIN = "ADMIN";
    private static final String ROLE_READER = "READER";
    private static final String ACTUATOR_PATHS = "/actuator/**";

    /**
     * Usuários vêm de variáveis de ambiente. Não há valor padrão de propósito:
     * sem as variáveis a aplicação não sobe.
     */
    @Bean
    public InMemoryUserDetailsManager userDetailsManager(
            PasswordEncoder encoder,
            @Value("${app.security.admin.username}") String adminUsername,
            @Value("${app.security.admin.password}") String adminPassword,
            @Value("${app.security.reader.username}") String readerUsername,
            @Value("${app.security.reader.password}") String readerPassword) {

        UserDetails admin = User.builder()
                .username(adminUsername)
                .password(encoder.encode(adminPassword))
                .roles(ROLE_ADMIN)
                .build();

        UserDetails reader = User.builder()
                .username(readerUsername)
                .password(encoder.encode(readerPassword))
                .roles(ROLE_READER)
                .build();

        return new InMemoryUserDetailsManager(admin, reader);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(ACTUATOR_PATHS).permitAll()
                        // Quem só lê (os SDKs) não consegue alterar nada
                        .requestMatchers(HttpMethod.GET, "/**").hasAnyRole(ROLE_ADMIN, ROLE_READER)
                        .anyRequest().hasRole(ROLE_ADMIN)
                )
                .httpBasic(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .build();
    }
}
