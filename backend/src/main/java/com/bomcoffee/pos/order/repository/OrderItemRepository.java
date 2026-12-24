package com.bomcoffee.pos.order.repository;

import com.bomcoffee.pos.order.entity.OrderItem;
import com.bomcoffee.pos.common.enums.OrderItemStatus;
import com.bomcoffee.pos.common.enums.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Repository
public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {
    boolean existsByProduct_Id(Long productId);

    List<OrderItem> findByOrderId(Long orderId);

    @EntityGraph(attributePaths = {"order", "order.table", "product"})
    List<OrderItem> findByIdIn(Collection<Long> ids);

    @EntityGraph(attributePaths = {"order", "order.table", "product", "product.category"})
    @Query("""
            SELECT i FROM OrderItem i JOIN i.order o JOIN i.product p LEFT JOIN p.category c
            WHERE i.status IN :statuses AND o.status <> :cancelledOrderStatus
              AND i.quantity > COALESCE(i.completedQuantity, 0)
              AND (c.name IS NULL OR LOWER(TRIM(c.name)) <> 'khác')
            ORDER BY i.createdAt, i.id
            """)
    List<OrderItem> findWorkingQueue(@Param("statuses") List<OrderItemStatus> statuses,
                                    @Param("cancelledOrderStatus") OrderStatus cancelledOrderStatus);

    @EntityGraph(attributePaths = {"order", "order.table", "product", "product.category"})
    @Query("""
            SELECT i FROM OrderItem i JOIN i.order o JOIN i.product p
            LEFT JOIN o.table t LEFT JOIN p.category c
            WHERE i.status IN :statuses
              AND COALESCE(i.updatedAt, i.createdAt) >= :fromTime
              AND COALESCE(i.updatedAt, i.createdAt) < :toTime
              AND (c.name IS NULL OR LOWER(TRIM(c.name)) <> 'khác')
              AND (:keyword = '' OR LOWER(p.name) LIKE :pattern ESCAPE '!'
                   OR LOWER(t.name) LIKE :pattern ESCAPE '!' OR STR(o.id) = :orderCode)
            ORDER BY i.updatedAt DESC, i.id DESC
            """)
    Page<OrderItem> findPreparationHistory(@Param("statuses") List<OrderItemStatus> statuses,
            @Param("fromTime") LocalDateTime fromTime, @Param("toTime") LocalDateTime toTime,
            @Param("keyword") String keyword, @Param("pattern") String pattern,
            @Param("orderCode") String orderCode, Pageable pageable);
}
