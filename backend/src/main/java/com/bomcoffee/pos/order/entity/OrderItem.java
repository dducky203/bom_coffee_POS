package com.bomcoffee.pos.order.entity;

import com.bomcoffee.pos.common.enums.OrderItemStatus;
import com.bomcoffee.pos.product.entity.Product;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "order_items")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class OrderItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnoreProperties({
            "items", "staff", "payments", "billiardSessions", "previousOrder",
            "hibernateLazyInitializer", "handler"
    })
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false)
    private Integer quantity = 1;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(length = 1000)
    private String note;

    @Column(name = "option_id", length = 36)
    private String optionId;

    @Column(name = "option_label", length = 100)
    private String optionLabel;

    @Column(name = "ice_percent")
    private Integer icePercent;

    @Column(name = "sugar_percent")
    private Integer sugarPercent;

    @Column(length = 50)
    private String size;

    @Column(length = 20)
    private String temperature;

    // Stable topping IDs, independent of display names. Null identifies legacy notes.
    @Column(name = "topping_key", length = 1000)
    private String toppingKey;

    @Version
    @Column(nullable = false, columnDefinition = "bigint default 0")
    private long version;

    // Cumulative counters preserve the original order line and its billing quantity.
    // Null counters on old rows are interpreted from their existing status.
    private Integer startedQuantity;
    private Integer completedQuantity;
    private Integer servedQuantity;
    // Explicit only for partial cancellation at checkout; null preserves legacy full cancellation.
    private Integer cancelledQuantity;

    public int getCancelledQuantity() {
        return cancelledQuantity != null ? cancelledQuantity : (status == OrderItemStatus.CANCELLED ? quantity : 0);
    }

    public int getBillableQuantity() {
        return Math.max(0, quantity - getCancelledQuantity());
    }

    public int getStartedQuantity() {
        return startedQuantity != null ? startedQuantity :
                (status == OrderItemStatus.IN_PROGRESS || status == OrderItemStatus.DONE || status == OrderItemStatus.SERVED ? quantity : 0);
    }

    public int getCompletedQuantity() {
        return completedQuantity != null ? completedQuantity :
                (status == OrderItemStatus.DONE || status == OrderItemStatus.SERVED ? quantity : 0);
    }

    public int getServedQuantity() {
        return servedQuantity != null ? servedQuantity : (status == OrderItemStatus.SERVED ? quantity : 0);
    }

    public void refreshPreparationStatus() {
        if (status == OrderItemStatus.CANCELLED) return;
        if (getStartedQuantity() < quantity) status = OrderItemStatus.PENDING;
        else if (getCompletedQuantity() < quantity) status = OrderItemStatus.IN_PROGRESS;
        else if (getServedQuantity() < quantity) status = OrderItemStatus.DONE;
        else status = OrderItemStatus.SERVED;
    }

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private OrderItemStatus status = OrderItemStatus.PENDING;

    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @Column(name = "source", nullable = false, length = 24)
    private String source = "STAFF";

    @CreationTimestamp
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;

    @PrePersist
    void prePersist() {
        if (status == null) {
            status = OrderItemStatus.PENDING;
        }
        if (quantity == null) {
            quantity = 1;
        }
    }
}
