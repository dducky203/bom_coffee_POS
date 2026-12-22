package com.bomcoffee.pos.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final SimpMessagingTemplate messagingTemplate;
    private final ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>> qrListeners = new ConcurrentHashMap<>();

    public SseEmitter subscribeQrTable(Long tableId) {
        var emitter = new SseEmitter(30 * 60 * 1000L);
        var listeners = qrListeners.computeIfAbsent(tableId, ignored -> new CopyOnWriteArrayList<>());
        listeners.add(emitter);
        Runnable remove = () -> {
            listeners.remove(emitter);
            if (listeners.isEmpty()) qrListeners.remove(tableId, listeners);
        };
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(ignored -> remove.run());
        try { emitter.send(SseEmitter.event().name("ready").data("ready")); }
        catch (IOException exception) { remove.run(); emitter.completeWithError(exception); }
        return emitter;
    }

    private void notifyQrTable(Long tableId, boolean closed) {
        List<SseEmitter> listeners = qrListeners.get(tableId);
        if (listeners == null) return;
        for (var emitter : listeners) {
            try {
                emitter.send(SseEmitter.event().name(closed ? "closed" : "refresh").data(closed ? "closed" : "refresh"));
                if (closed) emitter.complete();
            } catch (IOException exception) { emitter.completeWithError(exception); }
        }
    }

    public void broadcastQrMenuUpdate() {
        Runnable send = () -> qrListeners.values().forEach(listeners -> {
            for (var emitter : listeners) {
                try { emitter.send(SseEmitter.event().name("menu").data("menu")); }
                catch (IOException exception) { emitter.completeWithError(exception); }
            }
        });
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCommit() { send.run(); }
                    });
        } else send.run();
    }

    private void sendAfterCommit(String destination, Object payload) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCommit() { messagingTemplate.convertAndSend(destination, payload); }
                    });
        } else {
            messagingTemplate.convertAndSend(destination, payload);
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
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCommit() { notifyQrTable(tableId, payload instanceof java.util.Map<?, ?> map && "QR_SESSION_CLOSED".equals(map.get("type"))); }
            });
        } else notifyQrTable(tableId, payload instanceof java.util.Map<?, ?> map && "QR_SESSION_CLOSED".equals(map.get("type")));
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
