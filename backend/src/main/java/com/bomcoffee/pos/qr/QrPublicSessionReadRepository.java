package com.bomcoffee.pos.qr;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/** Read projections used to assemble the public QR session response. */
@Repository
public class QrPublicSessionReadRepository {
    private final JdbcTemplate jdbc;

    public QrPublicSessionReadRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> findOrderItems(Long orderId) {
        return jdbc.queryForList("""
                SELECT oi.id, p.name product_name, oi.quantity, oi.unit_price, oi.note, oi.status,
                       oi.source, oi.started_quantity, oi.completed_quantity, oi.served_quantity,
                       oi.cancelled_quantity
                FROM order_items oi
                JOIN products p ON p.id=oi.product_id
                WHERE oi.order_id=? ORDER BY oi.id
                """, orderId);
    }
}
