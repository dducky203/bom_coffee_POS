package com.bomcoffee.pos.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final SimpMessagingTemplate messagingTemplate;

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
    }

    /**
     * Broadcast tới tất cả sơ đồ bàn khi trạng thái bàn thay đổi
     */
    public void broadcastTableStatusUpdate(Object payload) {
        sendAfterCommit("/topic/tables", payload);
    }
}
