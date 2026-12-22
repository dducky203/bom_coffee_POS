package com.bomcoffee.pos.qr;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "qr_order_request_items")
@Getter @Setter
public class QrOrderRequestItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "request_id", nullable = false) private Long requestId;
    @Column(name = "line_index", nullable = false) private int lineIndex;
    @Column(name = "product_id", nullable = false) private Long productId;
    @Column(nullable = false) private int quantity;
    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2) private BigDecimal unitPrice;
    @Column(name = "created_at") private LocalDateTime createdAt;
}
