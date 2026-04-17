package com.collabflow.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionLocator;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "jwt.secret=test-secret-that-is-long-enough-for-hmac-256!!",
        "management.server.port=0"
})
class GatewayRoutesTest {

    @Autowired
    private RouteDefinitionLocator routeDefinitionLocator;

    @Test
    void frontendCatchAllIsPublicAndLast() {
        List<RouteDefinition> routes = routeDefinitionLocator.getRouteDefinitions().collectList().block();

        List<String> idsInOrder = routes.stream()
                .sorted((a, b) -> Integer.compare(a.getOrder(), b.getOrder()))
                .map(RouteDefinition::getId)
                .toList();
        assertEquals(
                List.of("task-service-tenant", "user-service", "notification-service", "frontend"), idsInOrder);

        RouteDefinition frontend = routes.stream()
                .filter(route -> route.getId().equals("frontend"))
                .findFirst()
                .orElseThrow();
        assertTrue(frontend.getFilters().isEmpty(), "frontend route must not carry the JwtAuth filter");
        assertTrue(frontend.getPredicates().stream()
                .anyMatch(p -> p.getName().equals("Path") && p.getArgs().values().contains("/**")));
    }

    @Test
    void apiRoutesCarryJwtAuthFilter() {
        List<RouteDefinition> routes = routeDefinitionLocator.getRouteDefinitions().collectList().block();

        for (String id : List.of("task-service-tenant", "user-service")) {
            RouteDefinition route = routes.stream()
                    .filter(r -> r.getId().equals(id))
                    .findFirst()
                    .orElseThrow();
            assertTrue(route.getFilters().stream().anyMatch(f -> f.getName().equals("JwtAuth")),
                    id + " must require JwtAuth");
        }
    }

    @Test
    void apiRoutesUseApiPrefixAndStripIt() {
        List<RouteDefinition> routes = routeDefinitionLocator.getRouteDefinitions().collectList().block();

        for (String id : List.of("task-service-tenant", "user-service")) {
            RouteDefinition route = routes.stream()
                    .filter(r -> r.getId().equals(id))
                    .findFirst()
                    .orElseThrow();
            assertTrue(route.getPredicates().stream()
                            .flatMap(p -> p.getArgs().values().stream())
                            .anyMatch(v -> v.startsWith("/api/")),
                    id + " must match /api/** paths so page routes stay unprefixed");
            assertTrue(route.getFilters().stream().anyMatch(f -> f.getName().equals("StripPrefix")),
                    id + " must strip the /api prefix before forwarding");
        }
    }
}
