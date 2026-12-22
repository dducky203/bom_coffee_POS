package com.bomcoffee.pos.notification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final SimpMessagingTemplate messagingTemplate;
    private final ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>> qrListeners = new ConcurrentHashMap<>();

    public SseEmitter subscribeQrTable(Long tableId) {
        var emitter = new SseEmitter(30 * 60 * 1000L);
        Runnable remove = () -> removeQrListener(tableId, emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(ignored -> remove.run());
        qrListeners.compute(tableId, (id, listeners) -> {
            var active = listeners == null ? new CopyOnWriteArrayList<SseEmitter>() : listeners;
            active.add(emitter);
            return active;
        });
        sendQrEvent(tableId, emitter, "ready");
        return emitter;
    }

    private void removeQrListener(Long tableId, SseEmitter emitter) {
        qrListeners.computeIfPresent(tableId, (id, listeners) -> {
            listeners.remove(emitter);
            return listeners.isEmpty() ? null : listeners;
        });
    }

    private void sendQrEvent(Long tableId, SseEmitter emitter, String event) {
        try {
            emitter.send(SseEmitter.event().name(event).data(event));
            if ("closed".equals(event)) {
                removeQrListener(tableId, emitter);
                emitter.complete();
            }
        } catch (IOException | IllegalStateException exception) {
            // The servlet container handles failures writing to the response.
            removeQrListener(tableId, emitter);
            log.debug("QR event {} could not be sent for table {}", event, tableId, exception);
        }
    }

    public void broadcastQrMenuUpdate() {
        afterCommit(() -> qrListeners.forEach((tableId, listeners) ->
                listeners.forEach(emitter -> sendQrEvent(tableId, emitter, "menu"))));
    }

    private void sendAfterCommit(String destination, Object payload) {
        afterCommit(() -> messagingTemplate.convertAndSend(destination, payload));
    }

    private void afterCommit(Runnable send) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { send.run(); }
            });
        } else {
            send.run();
        }
    }

    /**
     * Broadcast tới KDS khi có món mới hoặc trạng thái món thay đổi
     */
    public void broadcastKdsUpdate(Object payload) {
        sendAfterCommit("/topic/kds", payload);
    }

    /**
     * Broadcast tới màn hình bàn khi trạng thái order của bàn thay đổi
     */
    public void broadcastTableUpdate(Long tableId, Object payload) {
        sendAfterCommit("/topic/orders/" + tableId, payload);
        String event = payload instanceof Map<?, ?> map && "QR_SESSION_CLOSED".equals(map.get("type"))
                ? "closed" : "refresh";
        afterCommit(() -> {
            var listeners = qrListeners.get(tableId);
            if (listeners != null) listeners.forEach(emitter -> sendQrEvent(tableId, emitter, event));
        });
    }

    /**
     * Broadcast tới tất cả sơ đồ bàn khi trạng thái bàn thay đổi
     */
    public void broadcastTableStatusUpdate(Object payload) {
        sendAfterCommit("/topic/tables", payload);
    }

    public void broadcastQrUpdate(Object payload) {
        sendAfterCommit("/topic/qr-requests", payload);
    }
}
