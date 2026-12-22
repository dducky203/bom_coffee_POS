package com.bomcoffee.pos.notification;

import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class NotificationServiceTest {

    @Test
    void droppedCustomerStreamsDoNotInterruptOrderNotificationsAfterCommit() throws IOException {
        var messaging = mock(SimpMessagingTemplate.class);
        var notifications = new NotificationService(messaging);
        var event = Map.of("type", "QR_ORDER_REQUEST_CREATED");
        try (var emitters = mockConstruction(SseEmitter.class)) {
            var disconnected = notifications.subscribeQrTable(2L);
            var closed = notifications.subscribeQrTable(2L);
            var active = notifications.subscribeQrTable(2L);
            doThrow(new IOException("Connection closed")).when(disconnected).send(any(SseEmitter.SseEventBuilder.class));
            doThrow(new IllegalStateException("Emitter already completed")).when(closed).send(any(SseEmitter.SseEventBuilder.class));

            TransactionSynchronizationManager.setActualTransactionActive(true);
            TransactionSynchronizationManager.initSynchronization();
            try {
                notifications.broadcastTableUpdate(2L, event);
                notifications.broadcastQrUpdate(event);
                TransactionSynchronizationManager.getSynchronizations()
                        .forEach(TransactionSynchronization::afterCommit);
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
                TransactionSynchronizationManager.setActualTransactionActive(false);
            }

            verify(messaging).convertAndSend("/topic/qr-requests", event);
            notifications.broadcastQrMenuUpdate();
            verify(disconnected, times(2)).send(any(SseEmitter.SseEventBuilder.class));
            verify(closed, times(2)).send(any(SseEmitter.SseEventBuilder.class));
            verify(active, times(3)).send(any(SseEmitter.SseEventBuilder.class));
            verify(disconnected, never()).completeWithError(any());
            verify(closed, never()).completeWithError(any());
        }
    }
}
