package com.bomcoffee.pos.qr;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;
import java.time.LocalDateTime;
import java.math.BigDecimal;

@Entity
@Table(name = "qr_order_requests")
@Getter @Setter
public class QrOrderRequest {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "session_id", nullable = false)
    private Long sessionId;
    @Column(name = "order_id")
    private Long orderId;
    @Column(name = "idempotency_key", nullable = false, length = 80)
    private String idempotencyKey;
    @Column(nullable = false, length = 20)
    private String status;
    @Column(name = "items_json", nullable = false, columnDefinition = "json")
    private String itemsJson;
    @Column(name = "estimated_total", precision = 12, scale = 2)
    private BigDecimal estimatedTotal;
    @Column(name = "accepted_indexes", columnDefinition = "json")
    private String acceptedIndexes;
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;
    @Column(name = "created_at")
    private LocalDateTime createdAt;
    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;
    @Column(name = "reviewed_by")
    private Long reviewedBy;
    @Column(name = "announce_new_order", nullable = false)
    @ColumnDefault("false")
    private boolean announceNewOrder;
}
