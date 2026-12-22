package com.bomcoffee.pos.kds;

import com.bomcoffee.pos.billiard.service.BilliardService;
import com.bomcoffee.pos.category.entity.Category;
import com.bomcoffee.pos.common.enums.*;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.kds.service.impl.KdsServiceImpl;
import com.bomcoffee.pos.kds.dto.PreparationRequest;
import com.bomcoffee.pos.notification.NotificationService;
import com.bomcoffee.pos.order.controller.OrderController.AddItemRequest;
import com.bomcoffee.pos.order.controller.OrderController.SubmitOrderRequest;
import com.bomcoffee.pos.order.entity.*;
import com.bomcoffee.pos.order.repository.*;
import com.bomcoffee.pos.order.service.impl.OrderServiceImpl;
import com.bomcoffee.pos.payment.controller.PaymentController.*;
import com.bomcoffee.pos.payment.repository.PaymentRepository;
import com.bomcoffee.pos.payment.service.impl.PaymentServiceImpl;
import com.bomcoffee.pos.product.entity.Product;
import com.bomcoffee.pos.qr.QrSessionLifecycleRepository;
import com.bomcoffee.pos.qr.QrSessionLifecycleService;
import com.bomcoffee.pos.qr.TableSession;
import com.bomcoffee.pos.table.entity.RestaurantTable;
import com.bomcoffee.pos.table.repository.TableRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:checkout;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.flyway.enabled=false"
})
@Import({PaymentServiceImpl.class, OrderServiceImpl.class, KdsServiceImpl.class, QrSessionLifecycleRepository.class, QrSessionLifecycleService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CheckoutPreparationTest {
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager manager;
    @Autowired OrderRepository orders;
    @Autowired OrderItemRepository items;
    @Autowired OrderItemStatusLogRepository logs;
    @Autowired PaymentRepository payments;
    @Autowired TableRepository tables;
    @Autowired PaymentServiceImpl service;
    @Autowired OrderServiceImpl ordering;
    @Autowired KdsServiceImpl kds;
    @Autowired JdbcTemplate db;
    @MockBean BilliardService billiard;
    @MockBean NotificationService notifications;

    private Order seed(int quantity, int served) {
        return new TransactionTemplate(manager).execute(tx -> {
            var table = new RestaurantTable(); table.setName("Bàn test"); table.setType(TableType.DRINK); table.setStatus(TableStatus.SERVING); em.persist(table);
            var order = new Order(); order.setTable(table); em.persist(order);
            var category = new Category(); category.setName("Cà phê"); em.persist(category);
            var product = new Product(); product.setName("Cà phê test"); product.setBasePrice(BigDecimal.TEN); product.setCategory(category); em.persist(product);
            var item = new OrderItem(); item.setOrder(order); item.setProduct(product); item.setQuantity(quantity); item.setUnitPrice(BigDecimal.TEN);
            item.setStatus(served == quantity ? OrderItemStatus.SERVED : OrderItemStatus.IN_PROGRESS);
            item.setStartedQuantity(quantity); item.setCompletedQuantity(served); item.setServedQuantity(served);
            order.getItems().add(item); em.persist(item); order.recalculate(); em.flush();
            return order;
        });
    }
    private CheckoutRequest request(String amount) {
        var detail = new PaymentDetail(); detail.setMethod(PaymentMethod.CASH); detail.setAmount(new BigDecimal(amount));
        var request = new CheckoutRequest(); request.setDiscountAmount(BigDecimal.ZERO); request.setPayments(List.of(detail)); return request;
    }

    @Test void takeawayRequiresNameAndKeepsSimultaneousOrdersSeparate() throws Exception {
        var table = new TransactionTemplate(manager).execute(tx -> {
            var counter = new RestaurantTable();
            counter.setName("Mang về");
            counter.setType(TableType.DRINK);
            em.persist(counter);
            return counter;
        });
        var productId = seed(1, 0).getItems().getFirst().getProduct().getId();
        var invalid = takeawayRequest(table.getId(), productId, "  ");
        assertEquals("TAKEAWAY_CUSTOMER_NAME_REQUIRED",
                assertThrows(BusinessException.class, () -> ordering.submitOrder(invalid, null)).getErrorCode());

        Order first;
        Order second;
        try (var worker = Executors.newFixedThreadPool(2)) {
            var firstCall = worker.submit(() -> ordering.submitOrder(takeawayRequest(table.getId(), productId, " Lan "), null));
            var secondCall = worker.submit(() -> ordering.submitOrder(takeawayRequest(table.getId(), productId, "Minh"), null));
            first = firstCall.get(10, TimeUnit.SECONDS);
            second = secondCall.get(10, TimeUnit.SECONDS);
        }
        assertNotEquals(first.getId(), second.getId());
        assertEquals("Lan", first.getCustomerName());
        assertEquals("Minh", second.getCustomerName());
        assertEquals(2, ordering.getTakeawayQueue(table.getId()).size());
        assertNull(ordering.getActiveOrderByTable(table.getId()));

        var add = takeawayRequest(table.getId(), productId, "Lan");
        add.setOrderId(first.getId());
        ordering.submitOrder(add, null);
        assertEquals(2, items.findByOrderId(first.getId()).size());
        assertEquals(1, items.findByOrderId(second.getId()).size());

        service.prepay(first.getId(), request("20"), null);
        assertEquals(TableStatus.SERVING, tables.findById(table.getId()).orElseThrow().getStatus());
        assertEquals(OrderStatus.COMPLETED, ordering.getTakeawayQueue(table.getId()).stream()
                .filter(row -> row.id().equals(first.getId())).findFirst().orElseThrow().status());
        assertThrows(BusinessException.class, () -> ordering.submitOrder(add, null));
        ordering.cancelOrder(second.getId(), null);
        assertEquals(TableStatus.EMPTY, tables.findById(table.getId()).orElseThrow().getStatus());
        assertEquals(List.of(first.getId()), ordering.getTakeawayQueue(table.getId()).stream().map(row -> row.id()).toList());
        var handoff = new PreparationRequest();
        handoff.setAction("SERVE");
        handoff.setItems(items.findByOrderId(first.getId()).stream().map(item -> {
            var allocation = new PreparationRequest.Allocation();
            allocation.setItemId(item.getId());
            allocation.setQuantity(item.getQuantity());
            allocation.setExpectedVersion(item.getVersion());
            return allocation;
        }).toList());
        kds.prepare(handoff, null);
        assertTrue(ordering.getTakeawayQueue(table.getId()).isEmpty());
    }

    private SubmitOrderRequest takeawayRequest(Long tableId, Long productId, String name) {
        var line = new AddItemRequest();
        line.setProductId(productId);
        var request = new SubmitOrderRequest();
        request.setTableId(tableId);
        request.setCustomerName(name);
        request.setItems(List.of(line));
        return request;
    }

    @Test void checkoutCancelsOnlyUndeliveredQuantityAndBillsDeliveredPart() {
        var order = seed(5, 3); var other = seed(2, 0);
        long itemId = order.getItems().get(0).getId();
        var start = LocalDate.now().atStartOfDay();
        var revenueBefore = orders.sumDrinkItemRevenue(start, start.plusDays(1));
        var result = service.checkout(order.getId(), request("50"), null);
        assertEquals(0, result.get(0).getAmount().compareTo(new BigDecimal("30")));
        var saved = items.findById(itemId).orElseThrow();
        assertEquals(5, saved.getQuantity()); assertEquals(3, saved.getServedQuantity());
        assertEquals(2, saved.getCancelledQuantity()); assertEquals(3, saved.getBillableQuantity());
        assertEquals(1, saved.getVersion());
        assertEquals(0, orders.sumDrinkItemRevenue(start, start.plusDays(1)).subtract(revenueBefore).compareTo(new BigDecimal("30")));
        assertEquals(OrderItemStatus.CANCELLED, saved.getStatus());
        assertEquals(0, orders.findById(order.getId()).orElseThrow().getFinalAmount().compareTo(new BigDecimal("30")));
        assertEquals(TableStatus.EMPTY, tables.findById(order.getTable().getId()).orElseThrow().getStatus());
        assertEquals(OrderItemStatus.IN_PROGRESS, items.findById(other.getItems().get(0).getId()).orElseThrow().getStatus());
        assertFalse(kds.getQueue().stream().anyMatch(i -> i.getId().equals(itemId)));
        assertTrue(logs.findByOrderItemIdOrderByChangedAtDesc(itemId).get(0).getNote().contains("CHECKOUT_CANCEL: 2"));
        var today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        assertTrue(kds.getHistory(today, today, "CANCELLED", "#" + order.getId(), 0, 20).getContent().stream().anyMatch(i -> i.getId().equals(itemId)));
        assertThrows(BusinessException.class, () -> service.checkout(order.getId(), request("30"), null));
        assertEquals(1, payments.findByOrderId(order.getId()).size());
    }

    @Test void allUndeliveredCanReturnTableWithZeroPaymentIncludingLegacyPendingAndDone() {
        for (var status : List.of(OrderItemStatus.PENDING, OrderItemStatus.IN_PROGRESS, OrderItemStatus.DONE)) {
            var order = seed(2, 0); long itemId = order.getItems().get(0).getId();
            new TransactionTemplate(manager).executeWithoutResult(tx -> {
                var item = items.findById(itemId).orElseThrow(); item.setStatus(status);
                item.setStartedQuantity(null); item.setCompletedQuantity(null); item.setServedQuantity(null);
            });
            var result = service.checkout(order.getId(), request("20"), null);
            assertEquals(0, result.get(0).getAmount().signum());
            assertEquals(2, items.findById(itemId).orElseThrow().getCancelledQuantity());
            assertEquals(OrderStatus.COMPLETED, orders.findById(order.getId()).orElseThrow().getStatus());
        }
    }

    @Test void fullyServedAndPreviouslyCancelledItemsRemainUnchanged() {
        var order = seed(2, 2); long itemId = order.getItems().get(0).getId();
        service.checkout(order.getId(), request("20"), null);
        assertEquals(OrderItemStatus.SERVED, items.findById(itemId).orElseThrow().getStatus());
        assertTrue(logs.findByOrderItemIdOrderByChangedAtDesc(itemId).isEmpty());
        var cancelledOrder = seed(2, 0); long cancelledId = cancelledOrder.getItems().get(0).getId();
        new TransactionTemplate(manager).executeWithoutResult(tx -> items.findById(cancelledId).orElseThrow().setStatus(OrderItemStatus.CANCELLED));
        assertEquals(0, service.checkout(cancelledOrder.getId(), request("20"), null).get(0).getAmount().signum());
        assertTrue(logs.findByOrderItemIdOrderByChangedAtDesc(cancelledId).isEmpty());
    }

    @Test void returningTableClosesQrSessionAndRejectsPendingRequestsWithoutChargingThem() {
        var order = seed(2, 2);
        Long sessionId = new TransactionTemplate(manager).execute(tx -> {
            var session = new TableSession();
            session.setTableId(order.getTable().getId());
            session.setOrderId(order.getId());
            session.setAccessToken("e".repeat(64));
            session.setStatus("PAYMENT_REQUESTED");
            em.persist(session);
            em.flush();
            db.update("""
                    INSERT INTO qr_order_requests(session_id,idempotency_key,status,items_json,estimated_total)
                    VALUES (?, 'checkout-request', 'PENDING', '[]', 500)
                    """, session.getId());
            db.update("""
                    INSERT INTO qr_service_requests(session_id,type,status) VALUES (?, 'PAYMENT', 'PENDING')
                    """, session.getId());
            return session.getId();
        });

        var result = service.checkout(order.getId(), request("20"), null);

        assertEquals(0, result.getFirst().getAmount().compareTo(new BigDecimal("20")));
        assertEquals(TableStatus.EMPTY, tables.findById(order.getTable().getId()).orElseThrow().getStatus());
        assertEquals("CLOSED", db.queryForObject("SELECT status FROM table_sessions WHERE id=?", String.class, sessionId));
        assertEquals("REJECTED", db.queryForObject("SELECT status FROM qr_order_requests WHERE session_id=?", String.class, sessionId));
        assertEquals("COMPLETED", db.queryForObject("SELECT status FROM qr_service_requests WHERE session_id=?", String.class, sessionId));
    }

    @Test void prepaymentKeepsAllDrinksInKitchenAndChargesOriginalAmount() {
        var order = seed(3, 0); long itemId = order.getItems().get(0).getId();
        assertEquals(0, service.prepay(order.getId(), request("30"), null).get(0).getAmount().compareTo(new BigDecimal("30")));
        assertEquals(OrderItemStatus.IN_PROGRESS, items.findById(itemId).orElseThrow().getStatus());
        assertEquals(0, items.findById(itemId).orElseThrow().getCancelledQuantity());
        assertTrue(logs.findByOrderItemIdOrderByChangedAtDesc(itemId).isEmpty());
        assertTrue(kds.getQueue().stream().anyMatch(i -> i.getId().equals(itemId)));
    }

    @Test void prepaymentCannotReturnATableWithAnOpenQrVisit() {
        var order = seed(2, 2);
        Long sessionId = new TransactionTemplate(manager).execute(tx -> {
            var session = new TableSession();
            session.setTableId(order.getTable().getId());
            session.setOrderId(order.getId());
            session.setAccessToken("f".repeat(64));
            session.setStatus("ACTIVE");
            em.persist(session);
            return session.getId();
        });

        var error = assertThrows(BusinessException.class, () -> service.prepay(order.getId(), request("20"), null));
        assertEquals("QR_RETURN_TABLE_REQUIRED", error.getErrorCode());
        assertTrue(payments.findByOrderId(order.getId()).isEmpty());
        assertEquals(TableStatus.SERVING, tables.findById(order.getTable().getId()).orElseThrow().getStatus());
        assertEquals("ACTIVE", db.queryForObject("SELECT status FROM table_sessions WHERE id=?", String.class, sessionId));
    }

    @Test void invalidSplitPaymentRollsBackCancellationAndLeavesTableOpen() {
        var order = seed(5, 3); long itemId = order.getItems().get(0).getId();
        var request = request("20"); var second = new PaymentDetail(); second.setMethod(PaymentMethod.BANK_TRANSFER); second.setAmount(new BigDecimal("20"));
        request.setPayments(List.of(request.getPayments().get(0), second));
        assertThrows(BusinessException.class, () -> service.checkout(order.getId(), request, null));
        assertEquals(OrderItemStatus.IN_PROGRESS, items.findById(itemId).orElseThrow().getStatus());
        assertEquals(0, items.findById(itemId).orElseThrow().getCancelledQuantity());
        assertEquals(OrderStatus.OPEN, orders.findById(order.getId()).orElseThrow().getStatus());
        assertEquals(TableStatus.SERVING, tables.findById(order.getTable().getId()).orElseThrow().getStatus());
        assertTrue(payments.findByOrderId(order.getId()).isEmpty()); assertTrue(logs.findByOrderItemIdOrderByChangedAtDesc(itemId).isEmpty());
    }

    @Test void discountIsAppliedAfterRemovingUndeliveredItemsAndCannotCreateNegativeBill() {
        var order = seed(5, 3); var request = request("50"); request.setDiscountAmount(new BigDecimal("5"));
        assertEquals(0, service.checkout(order.getId(), request, null).get(0).getAmount().compareTo(new BigDecimal("25")));
        var second = seed(2, 0); var invalid = request("20"); invalid.setDiscountAmount(BigDecimal.ONE);
        assertThrows(BusinessException.class, () -> service.checkout(second.getId(), invalid, null));
        assertEquals(OrderStatus.OPEN, orders.findById(second.getId()).orElseThrow().getStatus());
    }
}
