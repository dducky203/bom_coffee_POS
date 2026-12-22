package com.bomcoffee.pos.table.entity;

import com.bomcoffee.pos.common.enums.TableStatus;
import com.bomcoffee.pos.common.enums.TableType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "restaurant_tables")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RestaurantTable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "zone_id")
    private Zone zone;

    @Column(nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TableType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TableStatus status = TableStatus.EMPTY;

    private Integer capacity;

    @Column(name = "is_active")
    @Builder.Default
    private Boolean active = true;

    @Column(name = "qr_token", unique = true, length = 64)
    private String qrToken;

    @Column(name = "qr_enabled", nullable = false)
    @Builder.Default
    private Boolean qrEnabled = true;

    @CreationTimestamp
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;

    public boolean isActive() {
        return active == null || Boolean.TRUE.equals(active);
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public boolean isTakeaway() {
        return type == TableType.DRINK && name != null && "Mang về".equalsIgnoreCase(name.strip());
    }
}
