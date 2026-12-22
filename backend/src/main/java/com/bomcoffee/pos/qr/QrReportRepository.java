package com.bomcoffee.pos.qr;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class QrReportRepository {
    private final JdbcTemplate jdbc;

    public Map<String, Object> getSummary(Timestamp start, Timestamp end) {
        return Map.of(
                "requests", jdbc.queryForList("""
                        SELECT status,COUNT(*) count FROM qr_order_requests
                        WHERE created_at>=? AND created_at<? GROUP BY status
                        """, start, end),
                "revenue", jdbc.queryForList("""
                        SELECT oi.source, COALESCE(SUM(oi.unit_price * (oi.quantity - COALESCE(oi.cancelled_quantity,0))
                            * CASE WHEN o.total_amount>0 THEN o.final_amount/o.total_amount ELSE 1 END),0) amount
                        FROM order_items oi JOIN orders o ON o.id=oi.order_id
                        WHERE o.status='COMPLETED' AND o.closed_at>=? AND o.closed_at<? GROUP BY oi.source
                        """, start, end),
                "topProducts", jdbc.queryForList("""
                        SELECT p.name, SUM(oi.quantity - COALESCE(oi.cancelled_quantity,0)) quantity
                        FROM order_items oi JOIN products p ON p.id=oi.product_id JOIN orders o ON o.id=oi.order_id
                        WHERE oi.source='CUSTOMER_QR' AND o.status='COMPLETED' AND o.closed_at>=? AND o.closed_at<?
                        GROUP BY p.id,p.name ORDER BY quantity DESC LIMIT 5
                        """, start, end),
                "averageReviewSeconds", jdbc.queryForObject("""
                        SELECT COALESCE(AVG(TIMESTAMPDIFF(SECOND,created_at,reviewed_at)),0) FROM qr_order_requests
                        WHERE reviewed_at IS NOT NULL AND created_at>=? AND created_at<?
                        """, BigDecimal.class, start, end),
                "averagePreparationSeconds", jdbc.queryForObject("""
                        SELECT COALESCE(AVG(TIMESTAMPDIFF(SECOND,oi.created_at,done.done_at)),0)
                        FROM order_items oi JOIN (
                            SELECT order_item_id, MIN(changed_at) done_at
                            FROM order_item_status_log WHERE to_status IN ('DONE','SERVED') GROUP BY order_item_id
                        ) done ON done.order_item_id=oi.id
                        WHERE oi.source='CUSTOMER_QR' AND oi.created_at>=? AND oi.created_at<?
                        """, BigDecimal.class, start, end),
                "sessions", jdbc.queryForObject("""
                        SELECT COUNT(*) FROM table_sessions WHERE opened_at>=? AND opened_at<?
                        """, Integer.class, start, end),
                "qrOrderCount", jdbc.queryForObject("""
                        SELECT COUNT(DISTINCT o.id) FROM orders o
                        JOIN order_items oi ON oi.order_id=o.id AND oi.source='CUSTOMER_QR'
                        WHERE o.status='COMPLETED' AND o.closed_at>=? AND o.closed_at<?
                        """, Integer.class, start, end),
                "allOrderCount", jdbc.queryForObject("""
                        SELECT COUNT(*) FROM orders WHERE status='COMPLETED' AND closed_at>=? AND closed_at<?
                        """, Integer.class, start, end)
        );
    }
}
