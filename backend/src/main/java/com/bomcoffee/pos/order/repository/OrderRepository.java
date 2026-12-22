package com.bomcoffee.pos.order.repository;

import com.bomcoffee.pos.order.entity.Order;
import com.bomcoffee.pos.order.dto.TakeawayOrderSummary;
import com.bomcoffee.pos.common.enums.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long>, JpaSpecificationExecutor<Order> {
    Optional<Order> findByTableIdAndStatus(Long tableId, OrderStatus status);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Order> findFirstByTableIdAndStatusOrderById(Long tableId, OrderStatus status);
    List<Order> findByStatus(OrderStatus status);

    @Query("""
            SELECT new com.bomcoffee.pos.order.dto.TakeawayOrderSummary(o.id, o.customerName, o.finalAmount, o.createdAt, o.status)
            FROM Order o WHERE o.table.id = :tableId AND (
                o.status = 'OPEN' OR (o.status IN ('COMPLETED', 'PAID') AND EXISTS (
                    SELECT 1 FROM OrderItem i WHERE i.order = o AND i.status IN ('PENDING', 'IN_PROGRESS', 'DONE')
                    AND i.quantity > COALESCE(i.servedQuantity, 0)
                ))
            )
            ORDER BY o.id DESC
            """)
    List<TakeawayOrderSummary> findTakeawayQueue(@Param("tableId") Long tableId);

    @Query("""
            SELECT DISTINCT o FROM Order o
            LEFT JOIN FETCH o.table
            LEFT JOIN FETCH o.staff
            LEFT JOIN FETCH o.previousOrder
            LEFT JOIN FETCH o.items i
            LEFT JOIN FETCH i.product
            WHERE o.id = :id
            """)
    Optional<Order> findByIdWithItems(@Param("id") Long id);

    @Query("""
            SELECT DISTINCT o FROM Order o
            LEFT JOIN FETCH o.billiardSessions
            WHERE o.id = :id
            """)
    Optional<Order> findByIdWithBilliardSessions(@Param("id") Long id);

    @Query("""
            SELECT DISTINCT o FROM Order o
            LEFT JOIN FETCH o.payments p
            LEFT JOIN FETCH p.cashier
            WHERE o.id = :id
            """)
    Optional<Order> findByIdWithPayments(@Param("id") Long id);

    @Query("""
            SELECT DISTINCT o FROM Order o
            LEFT JOIN FETCH o.table
            LEFT JOIN FETCH o.staff
            LEFT JOIN FETCH o.items i
            LEFT JOIN FETCH i.product
            WHERE o.table.id = :tableId AND o.status = :status
            """)
    Optional<Order> findByTableIdAndStatusWithItems(
            @Param("tableId") Long tableId,
            @Param("status") OrderStatus status);

    @Query("""
            SELECT DISTINCT o FROM Order o
            LEFT JOIN FETCH o.table
            LEFT JOIN FETCH o.staff
            LEFT JOIN FETCH o.items i
            LEFT JOIN FETCH i.product
            WHERE o.status = :status
            """)
    List<Order> findByStatusWithItems(@Param("status") OrderStatus status);

    @Query("""
            SELECT DISTINCT o FROM Order o
            LEFT JOIN FETCH o.billiardSessions
            WHERE o.id IN :ids
            """)
    List<Order> findWithBilliardSessionsByIdIn(@Param("ids") Collection<Long> ids);

    @Query("SELECT o FROM Order o WHERE o.status IN ('COMPLETED', 'PAID') AND o.closedAt BETWEEN :from AND :to")
    List<Order> findCompletedOrdersBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query("""
            SELECT DISTINCT o FROM Order o
            LEFT JOIN FETCH o.items i
            LEFT JOIN FETCH i.product
            WHERE o.status IN ('COMPLETED', 'PAID') AND o.closedAt BETWEEN :from AND :to
            """)
    List<Order> findCompletedOrdersBetweenWithItems(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query("""
            SELECT DISTINCT o FROM Order o
            LEFT JOIN FETCH o.staff
            WHERE o.status IN ('COMPLETED', 'PAID') AND o.closedAt BETWEEN :from AND :to
            """)
    List<Order> findCompletedOrdersBetweenWithStaff(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query("SELECT o FROM Order o WHERE o.table.id = :tableId AND o.status IN ('COMPLETED', 'PAID') AND o.closedAt >= :since ORDER BY o.closedAt DESC")
    List<Order> findRecentCompletedOrdersByTable(@Param("tableId") Long tableId, @Param("since") LocalDateTime since);

    Optional<Order> findFirstByTableIdAndStatusOrderByClosedAtDesc(Long tableId, OrderStatus status);

    @Query("""
            SELECT t.type, COALESCE(SUM(o.finalAmount), 0)
            FROM Order o
            LEFT JOIN o.table t
            WHERE o.status IN ('COMPLETED', 'PAID')
              AND o.closedAt >= :from AND o.closedAt < :to
            GROUP BY t.type
            """)
    List<Object[]> sumFinalAmountGroupedByTableType(
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    @Query("""
            SELECT COALESCE(SUM(i.unitPrice * (i.quantity - COALESCE(i.cancelledQuantity,
                CASE WHEN i.status = 'CANCELLED' THEN i.quantity ELSE 0 END))), 0)
            FROM OrderItem i
            JOIN i.order o
            WHERE o.status IN ('COMPLETED', 'PAID')
              AND o.closedAt >= :from AND o.closedAt < :to
            """)
    BigDecimal sumDrinkItemRevenue(
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    @Query("""
            SELECT COALESCE(SUM(s.totalAmount), 0)
            FROM BilliardSession s
            JOIN s.order o
            WHERE o.status IN ('COMPLETED', 'PAID')
              AND o.closedAt >= :from AND o.closedAt < :to
              AND s.totalAmount IS NOT NULL
            """)
    BigDecimal sumBilliardSessionRevenue(
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);
}
