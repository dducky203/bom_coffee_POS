package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.qr.dto.QrPublicSessionResponse.OrderItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

/** Read projections used to assemble the public QR session response. */
@Repository
public class QrPublicSessionReadRepository {
    private final JdbcTemplate jdbc;

    public QrPublicSessionReadRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<OrderItem> findOrderItems(Long orderId) {
        return jdbc.query("""
                SELECT oi.id, p.name product_name, oi.option_label, oi.quantity, oi.unit_price, oi.note, oi.status,
                       oi.source, oi.started_quantity, oi.completed_quantity, oi.served_quantity,
                       oi.cancelled_quantity
                FROM order_items oi
                JOIN products p ON p.id=oi.product_id
                WHERE oi.order_id=? ORDER BY oi.id
                """, (rs, rowNum) -> new OrderItem(
                rs.getLong("id"),
                rs.getString("product_name"),
                rs.getString("option_label"),
                rs.getObject("quantity", Integer.class),
                rs.getBigDecimal("unit_price"),
                rs.getString("note"),
                rs.getString("status"),
                rs.getString("source"),
                rs.getObject("started_quantity", Integer.class),
                rs.getObject("completed_quantity", Integer.class),
                rs.getObject("served_quantity", Integer.class),
                rs.getObject("cancelled_quantity", Integer.class)
        ), orderId);
    }
}
