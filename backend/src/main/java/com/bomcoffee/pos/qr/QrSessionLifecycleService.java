package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.notification.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class QrSessionLifecycleService {
    private final QrSessionLifecycleRepository sessions;
    private final NotificationService notifications;

    public boolean lockTable(Long tableId) {
        return sessions.lockTable(tableId);
    }

    public boolean lockVisitForOrder(Long orderId) {
        return sessions.lockVisitForOrder(orderId);
    }

    public void attachWaitingVisit(Long tableId, Long orderId) {
        sessions.attachWaitingSession(tableId, orderId);
    }

    public Optional<Map<String, Object>> findJoinableSession(Long tableId) {
        return sessions.findActiveSessionForUpdate(tableId).filter(session -> {
            if (isWaitingOrOpen(session)) return true;
            closeSession(((Number) session.get("id")).longValue(), tableId, null);
            return false;
        });
    }

    public void closeTableSession(Long tableId, Long staffId) {
        sessions.lockTable(tableId);
        var session = sessions.findActiveSessionForUpdate(tableId)
                .orElseThrow(() -> new BusinessException("Bàn không có phiên QR đang mở", "QR_SESSION_NOT_OPEN"));
        if ("OPEN".equals(session.get("order_status"))) {
            throw new BusinessException("Hãy trả bàn từ màn hình Order để kết thúc phiên QR.", "QR_RETURN_TABLE_REQUIRED");
        }
        closeSession(((Number) session.get("id")).longValue(), tableId, staffId);
    }

    public void requireNoOpenVisitForEmptyTable(Long tableId) {
        sessions.lockTable(tableId);
        if (sessions.findActiveSessionForUpdate(tableId)
                .filter(session -> "OPEN".equals(session.get("order_status"))).isPresent()) {
            throw new BusinessException("Hãy trả bàn từ màn hình Order để kết thúc phiên QR.", "QR_RETURN_TABLE_REQUIRED");
        }
    }

    public Map<String, Object> requireSameVisit(Long tableId, Long expectedSessionId) {
        return sessions.findActiveSessionForUpdate(tableId)
                .filter(session -> expectedSessionId.equals(((Number) session.get("id")).longValue())
                        && isWaitingOrOpen(session))
                .orElseThrow(() -> new BusinessException("Phiên phục vụ đã kết thúc. Vui lòng quét lại mã QR.", "QR_SESSION_CLOSED"));
    }

    private static boolean isWaitingOrOpen(Map<String, Object> session) {
        return session.get("order_id") == null || "OPEN".equals(session.get("order_status"));
    }

    public void endVisit(Long orderId, Long tableId, Long staffId, boolean paid) {
        sessions.closeSessionsForOrder(orderId, staffId);
        sessions.finishRequestsForOrder(orderId, staffId, paid,
                paid ? "Bàn đã thanh toán và trả bàn" : "Khách rời bàn, đơn đã hủy");
        notifyClosed(tableId);
    }

    private void closeSession(Long sessionId, Long tableId, Long staffId) {
        if (sessions.closeSession(sessionId, staffId) == 0) return;
        sessions.cancelRequestsForSession(sessionId, staffId, "Phiên phục vụ đã kết thúc");
        notifyClosed(tableId);
    }

    private void notifyClosed(Long tableId) {
        if (tableId != null) {
            notifications.broadcastTableUpdate(tableId, Map.of("type", "QR_SESSION_CLOSED"));
        }
        notifications.broadcastQrUpdate(Map.of("type", "QR_SESSION_CLOSED"));
    }
}
