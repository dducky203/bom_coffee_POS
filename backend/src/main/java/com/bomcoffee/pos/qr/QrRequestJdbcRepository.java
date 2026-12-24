package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.qr.QrOrderingDtos.OrderAnnouncement;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class QrRequestJdbcRepository {
    private final JdbcTemplate jdbc;

    public Optional<Map<String, Object>> findSubmission(long sessionId, String key) {
        return jdbc.queryForList("""
                SELECT id,status,items_json FROM qr_order_requests WHERE session_id=? AND idempotency_key=?
                """, sessionId, key).stream().findFirst();
    }

    public int countRecentSubmissions(long sessionId, LocalDateTime since) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM qr_order_requests WHERE session_id=? AND created_at>=?
                """, Integer.class, sessionId, Timestamp.valueOf(since));
    }

    public int countPendingSubmissions(long sessionId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM qr_order_requests WHERE session_id=? AND status='PENDING'",
                Integer.class, sessionId);
    }

    public void insertSubmission(long sessionId, String key, String itemsJson, BigDecimal total, boolean announceNewOrder) {
        jdbc.update("""
                INSERT INTO qr_order_requests(session_id,idempotency_key,status,items_json,estimated_total,created_at,announce_new_order)
                VALUES (?,?,'PENDING',?,?,NOW(6),?)
                """, sessionId, key, itemsJson, total, announceNewOrder);
    }

    public Map<String, Object> findSubmissionResult(long sessionId, String key) {
        return jdbc.queryForMap("SELECT id,status FROM qr_order_requests WHERE session_id=? AND idempotency_key=?",
                sessionId, key);
    }

    public void insertSnapshot(long requestId, int index, Long productId, int quantity, BigDecimal price, String optionLabel) {
        jdbc.update("""
                INSERT INTO qr_order_request_items(request_id,line_index,product_id,quantity,unit_price,option_label) VALUES (?,?,?,?,?,?)
                """, requestId, index, productId, quantity, price, optionLabel);
    }

    public Optional<Map<String, Object>> findForReview(Long id) {
        return jdbc.queryForList("""
                SELECT r.*,s.table_id,s.order_id session_order_id,s.status session_status
                FROM qr_order_requests r JOIN table_sessions s ON s.id=r.session_id WHERE r.id=? FOR UPDATE
                """, id).stream().findFirst();
    }

    public List<Map<String, Object>> findPending() {
        return jdbc.queryForList("""
                SELECT r.id,r.status,r.items_json,r.estimated_total,r.created_at,t.name table_name,t.id table_id,
                       GREATEST(0, TIMESTAMPDIFF(SECOND, r.created_at, NOW(6))) AS wait_seconds
                FROM qr_order_requests r JOIN table_sessions s ON s.id=r.session_id
                JOIN restaurant_tables t ON t.id=s.table_id JOIN orders o ON o.id=s.order_id
                WHERE r.status='PENDING' AND s.status IN ('ACTIVE','PAYMENT_REQUESTED') AND o.status='OPEN'
                ORDER BY r.created_at
                """);
    }

    public List<OrderAnnouncement> findRecentAnnouncements() {
        return jdbc.query("""
                SELECT r.id,t.name table_name
                FROM qr_order_requests r JOIN table_sessions s ON s.id=r.session_id
                JOIN restaurant_tables t ON t.id=s.table_id
                WHERE r.announce_new_order=TRUE
                ORDER BY r.id DESC LIMIT 50
                """, (rs, rowNum) -> new OrderAnnouncement(rs.getLong("id"), rs.getString("table_name")));
    }

    public record HistoryRows(List<Map<String, Object>> items, long total) {}

    public HistoryRows findHistory(String status, Long tableId, LocalDate from, LocalDate to, int page, int size) {
        StringBuilder filter = new StringBuilder("""
                 FROM qr_order_requests r JOIN table_sessions s ON s.id=r.session_id
                 JOIN restaurant_tables t ON t.id=s.table_id WHERE 1=1
                """);
        List<Object> filters = new ArrayList<>();
        if ("RESOLVED".equals(status)) {
            filter.append(" AND r.status<>'PENDING'");
        } else if (status != null && !status.isBlank()) {
            filter.append(" AND r.status=?");
            filters.add(status);
        }
        if (tableId != null) {
            filter.append(" AND t.id=?");
            filters.add(tableId);
        }
        if (from != null) {
            filter.append(" AND r.created_at>=?");
            filters.add(Timestamp.valueOf(from.atStartOfDay()));
        }
        if (to != null) {
            filter.append(" AND r.created_at<?");
            filters.add(Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*)" + filter, Long.class, filters.toArray());
        filters.add(size);
        filters.add((long) page * size);
        var items = jdbc.queryForList("""
                SELECT r.id,r.status,r.items_json,r.accepted_indexes,r.rejection_reason,r.estimated_total,
                       r.created_at,r.reviewed_at,t.id table_id,t.name table_name
                """ + filter + " ORDER BY r.created_at DESC,r.id DESC LIMIT ? OFFSET ?", filters.toArray());
        return new HistoryRows(items, total == null ? 0 : total);
    }

    public void recordApproval(Long id, String status, String acceptedIndexes, String reason, Long orderId, Long staffId) {
        jdbc.update("""
                UPDATE qr_order_requests SET status=?,accepted_indexes=?,rejection_reason=?,order_id=?,
                    reviewed_at=NOW(6),reviewed_by=? WHERE id=?
                """, status, acceptedIndexes, reason, orderId, staffId, id);
    }

    public int reject(Long id, String reason, Long staffId) {
        return jdbc.update("""
                UPDATE qr_order_requests SET status='REJECTED',rejection_reason=?,reviewed_at=NOW(6),reviewed_by=?
                WHERE id=? AND status='PENDING'
                """, reason, staffId, id);
    }

    public Optional<Long> findTableForOrderRequest(Long id) {
        return jdbc.query("""
                SELECT s.table_id FROM qr_order_requests r JOIN table_sessions s ON s.id=r.session_id WHERE r.id=?
                """, (rs, index) -> rs.getLong("table_id"), id).stream().findFirst();
    }

    public Optional<Map<String, Object>> findOpenHelpRequest(long sessionId, String type) {
        return jdbc.queryForList("""
                SELECT id FROM qr_service_requests WHERE session_id=? AND type=? AND status IN ('PENDING','ACKNOWLEDGED')
                """, sessionId, type).stream().findFirst();
    }

    public int countRecentHelpRequests(long sessionId, LocalDateTime since) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM qr_service_requests WHERE session_id=? AND created_at>=?
                """, Integer.class, sessionId, Timestamp.valueOf(since));
    }

    public void insertHelpRequest(long sessionId, String type, String note) {
        jdbc.update("""
                INSERT INTO qr_service_requests(session_id,type,note,status,created_at) VALUES (?,?,?,'PENDING',NOW(6))
                """, sessionId, type, note);
    }

    public List<Map<String, Object>> findPendingHelp() {
        return jdbc.queryForList("""
                SELECT h.id,h.type,h.status,h.note,h.created_at,t.id table_id,t.name table_name,
                       GREATEST(0, TIMESTAMPDIFF(SECOND, h.created_at, NOW(6))) AS wait_seconds
                FROM qr_service_requests h JOIN table_sessions s ON s.id=h.session_id
                JOIN restaurant_tables t ON t.id=s.table_id
                WHERE h.status IN ('PENDING','ACKNOWLEDGED') ORDER BY h.created_at
                """);
    }

    public Optional<Long> findTableForHelpRequest(Long id) {
        return jdbc.query("""
                SELECT s.table_id FROM qr_service_requests h JOIN table_sessions s ON s.id=h.session_id WHERE h.id=?
                """, (rs, index) -> rs.getLong("table_id"), id).stream().findFirst();
    }

    public int completeHelp(Long id) {
        return jdbc.update("""
                UPDATE qr_service_requests SET status='COMPLETED',handled_at=NOW(6)
                WHERE id=? AND status IN ('PENDING','ACKNOWLEDGED')
                """, id);
    }

    public int acknowledgeHelp(Long id) {
        return jdbc.update("UPDATE qr_service_requests SET status='ACKNOWLEDGED' WHERE id=? AND status='PENDING'", id);
    }

    public void cancelPaymentHelpForTable(Long tableId) {
        jdbc.update("""
                UPDATE qr_service_requests SET status='CANCELLED',handled_at=NOW(6)
                WHERE session_id IN (SELECT id FROM table_sessions WHERE table_id=? AND status='ACTIVE')
                  AND type='PAYMENT' AND status IN ('PENDING','ACKNOWLEDGED')
                """, tableId);
    }
}
