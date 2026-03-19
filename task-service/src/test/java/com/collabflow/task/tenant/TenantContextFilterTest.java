package com.collabflow.task.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.ServletException;

class TenantContextFilterTest {

    private final TenantContextFilter filter = new TenantContextFilter();

    @Test
    void extractsWorkspaceIdAndClearsAfterRequest() throws Exception {
        UUID workspaceId = UUID.randomUUID();
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/workspaces/" + workspaceId + "/projects");
        AtomicReference<UUID> seen = new AtomicReference<>();

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> seen.set(TenantContext.get().orElse(null)));

        assertEquals(workspaceId, seen.get());
        assertTrue(TenantContext.get().isEmpty());
    }

    @Test
    void clearsContextEvenWhenChainThrows() {
        UUID workspaceId = UUID.randomUUID();
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/workspaces/" + workspaceId + "/projects");

        assertThrows(ServletException.class, () -> filter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> {
                    throw new ServletException("boom");
                }));
        assertTrue(TenantContext.get().isEmpty());
    }

    @Test
    void nonTenantPathSetsNothing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/internal/projects/abc/access/def");
        AtomicReference<UUID> seen = new AtomicReference<>(UUID.randomUUID());

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> seen.set(TenantContext.get().orElse(null)));

        assertEquals(null, seen.get());
    }
}
