package ai.codity.scheduler.ws;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Raw (non-STOMP) WebSocket at /ws/metrics. The dashboard is a pure consumer,
 * so plain JSON text frames beat a STOMP broker for simplicity. Sessions are
 * tracked here; anything in the app can broadcast().
 */
@Component
public class MetricsSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(MetricsSocketHandler.class);
    private final Set<WebSocketSession> sessions = ConcurrentHashMap.newKeySet();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.add(session);
        log.info("ws client connected: {} ({} total)", session.getId(), sessions.size());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
        log.info("ws client disconnected: {} ({} total)", session.getId(), sessions.size());
    }

    /** Fan a JSON payload out to every connected client. Dead sessions are pruned. */
    public void broadcast(String json) {
        TextMessage msg = new TextMessage(json);
        for (WebSocketSession s : sessions) {
            try {
                if (s.isOpen()) {
                    synchronized (s) { s.sendMessage(msg); }
                } else {
                    sessions.remove(s);
                }
            } catch (IOException e) {
                sessions.remove(s);
            }
        }
    }

    public int clientCount() { return sessions.size(); }
}
