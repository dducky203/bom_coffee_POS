package com.bomcoffee.pos.qr;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class QrSessionLifecycleRepository {
    private final JdbcTemplate jdbc;

    public void lockVisitForOrder(Long orderId) {
        jdbc.queryForList("""
                SELECT id FROM restaurant_tables
                WHERE id=(SELECT table_id FROM orders WHERE id=?) FOR UPDATE
                """, orderId);
        jdbc.queryForList("""
                SELECT id FROM table_sessions
                WHERE order_id=? AND status IN ('ACTIVE','PAYMENT_REQUESTED') FOR UPDATE
                """, orderId);
    }

    public boolean hasPendingOrderRequests(Long orderId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM qr_order_requests r
                JOIN table_sessions s ON s.id=r.session_id
                WHERE s.order_id=? AND s.status IN ('ACTIVE','PAYMENT_REQUESTED') AND r.status='PENDING'
                """, Integer.class, orderId);
        return count != null && count > 0;
    }

    public Optional<Map<String, Object>> findActiveSessionForUpdate(Long tableId) {
        return jdbc.queryForList("""
                SELECT s.*, (SELECT t.name FROM restaurant_tables t WHERE t.id=s.table_id) table_name,
                       (SELECT o.status FROM orders o WHERE o.id=s.order_id) order_status
                FROM table_sessions s
                WHERE s.table_id=? AND s.status IN ('ACTIVE','PAYMENT_REQUESTED')
                ORDER BY s.id DESC LIMIT 1 FOR UPDATE
                """, tableId).stream().findFirst();
    }

    public int closeSessionsForOrder(Long orderId, Long staffId) {
        return jdbc.update("""
                UPDATE table_sessions SET status='CLOSED',closed_at=NOW(6),closed_by=?
                WHERE order_id=? AND status IN ('ACTIVE','PAYMENT_REQUESTED')
                """, staffId, orderId);
    }

    public int closeSession(Long sessionId, Long staffId) {
        return jdbc.update("""
                UPDATE table_sessions SET status='CLOSED',closed_at=NOW(6),closed_by=?
                WHERE id=? AND status IN ('ACTIVE','PAYMENT_REQUESTED')
                """, staffId, sessionId);
    }

    public void finishRequestsForOrder(Long orderId, Long staffId, boolean paid, String reason) {
        jdbc.update("""
                UPDATE qr_order_requests SET status='REJECTED',rejection_reason=?,reviewed_at=NOW(6),reviewed_by=?
                WHERE session_id IN (SELECT id FROM table_sessions WHERE order_id=?) AND status='PENDING'
                """, reason, staffId, orderId);
        jdbc.update("""
                UPDATE qr_service_requests SET status=CASE WHEN type='PAYMENT' AND ? THEN 'COMPLETED' ELSE 'CANCELLED' END,
                       handled_at=NOW(6)
                WHERE session_id IN (SELECT id FROM table_sessions WHERE order_id=?)
                  AND status IN ('PENDING','ACKNOWLEDGED')
                """, paid, orderId);
    }

    public void cancelRequestsForSession(Long sessionId, Long staffId, String reason) {
        jdbc.update("""
                UPDATE qr_order_requests SET status='REJECTED',rejection_reason=?,reviewed_at=NOW(6),reviewed_by=?
                WHERE session_id=? AND status='PENDING'
                """, reason, staffId, sessionId);
        jdbc.update("""
                UPDATE qr_service_requests SET status='CANCELLED',handled_at=NOW(6)
                WHERE session_id=? AND status IN ('PENDING','ACKNOWLEDGED')
                """, sessionId);
    }
}
