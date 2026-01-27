// gateway/src/main/java/com/collabflow/gateway/security/SecurityConfig.java
package com.collabflow.gateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    // Auth for proxied routes is enforced by JwtAuthGatewayFilterFactory (see
    // application.yml).
    // Every new route MUST include the JwtAuth filter unless intentionally public.
    // Actuator is isolated on the management port and restricted to localhost.

    @Bean
    public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        http
                .csrf(csrf -> csrf.disable())
                .authorizeExchange(ex -> ex
                        .anyExchange().permitAll() // allow all for now; gateway's JwtAuthFilter handles auth
                );
        return http.build();
    }
}
