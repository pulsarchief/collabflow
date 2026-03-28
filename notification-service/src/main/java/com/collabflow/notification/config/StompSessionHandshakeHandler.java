package com.collabflow.notification.config;

import java.util.List;
import java.util.Map;

import org.springframework.context.Lifecycle;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.context.ServletContextAware;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.SubProtocolCapable;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.server.HandshakeFailureException;
import org.springframework.web.socket.server.HandshakeHandler;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;

import com.collabflow.notification.service.SessionRegistry;

import jakarta.servlet.ServletContext;
import lombok.RequiredArgsConstructor;

/**
 * Captures live {@link WebSocketSession}s so they can be closed server-side
 * (member removal / workspace suspension) while delegating the actual
 * handshake and STOMP sub-protocol handling to Spring's defaults.
 */
@Component
@RequiredArgsConstructor
public class StompSessionHandshakeHandler implements HandshakeHandler, Lifecycle, ServletContextAware {

    private final SessionRegistry sessionRegistry;
    private final DefaultHandshakeHandler delegate = new DefaultHandshakeHandler();

    @Override
    public boolean doHandshake(ServerHttpRequest request, ServerHttpResponse response,
            WebSocketHandler wsHandler, Map<String, Object> attributes) throws HandshakeFailureException {
        WebSocketHandler capturing = new SessionCapturingDecorator(wsHandler, sessionRegistry);
        return delegate.doHandshake(request, response, capturing, attributes);
    }

    @Override
    public void setServletContext(ServletContext servletContext) {
        delegate.setServletContext(servletContext);
    }

    @Override
    public void start() {
        delegate.start();
    }

    @Override
    public void stop() {
        delegate.stop();
    }

    @Override
    public boolean isRunning() {
        return delegate.isRunning();
    }

    static class SessionCapturingDecorator extends WebSocketHandlerDecorator implements SubProtocolCapable {

        private final SessionRegistry registry;

        SessionCapturingDecorator(WebSocketHandler delegate, SessionRegistry registry) {
            super(delegate);
            this.registry = registry;
        }

        @Override
        public void afterConnectionEstablished(WebSocketSession session) throws Exception {
            registry.register(session);
            super.afterConnectionEstablished(session);
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus closeStatus) throws Exception {
            registry.removeSession(session.getId());
            super.afterConnectionClosed(session, closeStatus);
        }

        @Override
        public List<String> getSubProtocols() {
            WebSocketHandler last = getLastHandler();
            if (last instanceof SubProtocolCapable capable) {
                return capable.getSubProtocols();
            }
            return List.of();
        }
    }
}
