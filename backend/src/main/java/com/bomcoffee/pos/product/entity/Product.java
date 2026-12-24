package com.bomcoffee.pos.product.entity;

import com.bomcoffee.pos.category.entity.Category;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@DynamicUpdate
@Table(name = "products")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(name = "base_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal basePrice;

    @Column(name = "is_active")
    private boolean active = true;
    @Column(name = "sold_out", nullable = false)
    private boolean soldOut = false;

    @Column(name = "track_inventory")
    private boolean trackInventory = false;

    @Builder.Default
    @Column(name = "has_drink_options")
    private boolean hasDrinkOptions = true;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "option_group", columnDefinition = "json")
    private ProductOptionGroup optionGroup;

    public String resolveOptionLabel(String optionId) {
        if (optionGroup != null) return optionGroup.resolveLabel(optionId);
        if (optionId != null) throw ProductOptionGroup.invalid("Món này hiện không có nhóm lựa chọn. Hãy chọn lại món.");
        return null;
    }

    @CreationTimestamp
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;
}
