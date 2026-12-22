package com.bomcoffee.pos.qr;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class QrSessionLifecycleRepository {
    private final JdbcTemplate jdbc;

    public boolean lockTable(Long tableId) {
        return !jdbc.queryForList("SELECT id FROM restaurant_tables WHERE id=? FOR UPDATE", tableId).isEmpty();
    }

    public Optional<Long> findTableIdByToken(String accessToken) {
        return jdbc.queryForList("SELECT table_id FROM table_sessions WHERE access_token=?", Long.class, accessToken)
                .stream().findFirst();
    }

    public Optional<Map<String, Object>> findByToken(String accessToken, boolean lock) {
        return jdbc.queryForList("""
                SELECT s.*, (SELECT t.name FROM restaurant_tables t WHERE t.id=s.table_id) table_name,
                       (SELECT t.status FROM restaurant_tables t WHERE t.id=s.table_id) table_status,
                       (SELECT o.status FROM orders o WHERE o.id=s.order_id) order_status
                FROM table_sessions s WHERE s.access_token=?
                """ + (lock ? " FOR UPDATE" : ""), accessToken).stream().findFirst();
    }

    public Map<String, Object> createSession(Long tableId, Long orderId, String accessToken, Long staffId) {
        jdbc.update("""
                INSERT INTO table_sessions(table_id,order_id,access_token,status,failed_joins,opened_at,token_issued_at,opened_by)
                VALUES (?,?,?,'ACTIVE',0,NOW(6),NOW(6),?)
                """, tableId, orderId, accessToken, staffId);
        return jdbc.queryForMap("""
                SELECT s.*, t.name table_name FROM table_sessions s
                JOIN restaurant_tables t ON t.id=s.table_id WHERE s.access_token=?
                """, accessToken);
    }

    public void rotateToken(long sessionId, String accessToken) {
        jdbc.update("UPDATE table_sessions SET access_token=?,token_issued_at=NOW(6) WHERE id=?", accessToken, sessionId);
    }

    public void attachWaitingSession(Long tableId, Long orderId) {
        jdbc.update("""
                UPDATE table_sessions SET order_id=?
                WHERE table_id=? AND order_id IS NULL AND status IN ('ACTIVE','PAYMENT_REQUESTED')
                """, orderId, tableId);
    }

    public int resetPin(Long tableId, String salt, String hash, String accessToken) {
        return jdbc.update("""
                UPDATE table_sessions SET pin_salt=?,pin_hash=?,failed_joins=0,locked_until=NULL,
                    access_token=?,token_issued_at=NOW(6)
                WHERE table_id=? AND status IN ('ACTIVE','PAYMENT_REQUESTED')
                """, salt, hash, accessToken, tableId);
    }

    public int reopenPaymentRequestedSession(Long tableId) {
        return jdbc.update("UPDATE table_sessions SET status='ACTIVE' WHERE table_id=? AND status='PAYMENT_REQUESTED'", tableId);
    }

    public List<Map<String, Object>> findActiveSessions() {
        return jdbc.queryForList("""
                SELECT s.id,s.table_id,t.name table_name,t.status table_status,s.order_id,s.status,s.opened_at
                FROM table_sessions s JOIN restaurant_tables t ON t.id=s.table_id
                WHERE s.status IN ('ACTIVE','PAYMENT_REQUESTED') ORDER BY t.name,s.id
                """);
    }

    public boolean lockVisitForOrder(Long orderId) {
        jdbc.queryForList("""
                SELECT id FROM restaurant_tables
                WHERE id=(SELECT table_id FROM orders WHERE id=?) FOR UPDATE
                """, orderId);
        return !jdbc.queryForList("""
                SELECT id FROM table_sessions
                WHERE order_id=? AND status IN ('ACTIVE','PAYMENT_REQUESTED') FOR UPDATE
                """, orderId).isEmpty();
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
