package com.bomcoffee.pos.kds;

import com.bomcoffee.pos.category.entity.Category;
import com.bomcoffee.pos.common.enums.*;
import com.bomcoffee.pos.kds.service.impl.KdsServiceImpl;
import com.bomcoffee.pos.notification.NotificationService;
import com.bomcoffee.pos.order.entity.*;
import com.bomcoffee.pos.order.repository.*;
import com.bomcoffee.pos.product.entity.Product;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:kds;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.flyway.enabled=false"
})
@Import(KdsServiceImpl.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class KdsPersistenceTest {
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager manager;
    @Autowired OrderItemRepository items;
    @Autowired KdsServiceImpl service;
    @MockBean NotificationService notifications;

    private TransactionTemplate tx() { return new TransactionTemplate(manager); }

    private OrderItem seed(int quantity, OrderItemStatus status) {
        return tx().execute(tx -> {
            var category = new Category(); category.setName("Nước ép"); em.persist(category);
            var product = new Product(); product.setName("Cam"); product.setBasePrice(BigDecimal.TEN); product.setCategory(category); em.persist(product);
            var order = new Order(); em.persist(order);
            var item = new OrderItem(); item.setOrder(order); item.setProduct(product); item.setQuantity(quantity);
            item.setUnitPrice(BigDecimal.TEN); item.setStatus(status); em.persist(item); em.flush();
            return item;
        });
    }

    @Test void progressSurvivesReloadAndRepeatedRequestIsRejected() {
        var original = seed(5, OrderItemStatus.IN_PROGRESS);
        var request = KdsServiceTest.request("COMPLETE", original, 3);
        service.prepare(request, null);
        var reloaded = items.findById(original.getId()).orElseThrow();
        assertEquals(3, reloaded.getCompletedQuantity()); assertEquals(5, reloaded.getQuantity());
        assertEquals(OrderItemStatus.IN_PROGRESS, reloaded.getStatus()); assertEquals(original.getVersion() + 1, reloaded.getVersion());
        assertThrows(OptimisticLockingFailureException.class, () -> service.prepare(request, null));
        assertEquals(3, items.findById(original.getId()).orElseThrow().getCompletedQuantity());
    }

    @Test void serviceDeliveryRemovesOnlyDeliveredRowsFromQueueAndRecordsHistory() {
        var accepted = seed(3, OrderItemStatus.IN_PROGRESS);
        var later = seed(2, OrderItemStatus.IN_PROGRESS);
        var firstDelivery = KdsServiceTest.request("SERVE", accepted, 1);
        service.prepare(firstDelivery, null);
        assertThrows(OptimisticLockingFailureException.class, () -> service.prepare(firstDelivery, null));
        var remaining = items.findById(accepted.getId()).orElseThrow();
        assertEquals(1, remaining.getServedQuantity());
        assertTrue(service.getQueue().stream().anyMatch(i -> i.getId().equals(accepted.getId())));
        service.prepare(KdsServiceTest.request("SERVE", remaining, 2), null);
        assertFalse(service.getQueue().stream().anyMatch(i -> i.getId().equals(accepted.getId())));
        assertTrue(service.getQueue().stream().anyMatch(i -> i.getId().equals(later.getId())));
        var date = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        assertTrue(service.getHistory(date, date, "SERVED", "#" + accepted.getOrder().getId(), 0, 20)
                .getContent().stream().anyMatch(i -> i.getId().equals(accepted.getId())));
    }

    @Test void concurrentDatabaseWritersCannotCommitTheSameVersion() throws Exception {
        var original = seed(5, OrderItemStatus.IN_PROGRESS);
        var barrier = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        Callable<Boolean> complete = () -> {
            try {
                tx().executeWithoutResult(tx -> {
                    var item = items.findById(original.getId()).orElseThrow();
                    try { barrier.await(5, TimeUnit.SECONDS); }
                    catch (Exception ex) { throw new RuntimeException(ex); }
                    item.setStartedQuantity(5); item.setCompletedQuantity(3); item.setServedQuantity(0);
                    items.saveAndFlush(item);
                });
                return true;
            } catch (OptimisticLockingFailureException ex) { return false; }
        };
        try {
            var first = executor.submit(complete); var second = executor.submit(complete);
            assertNotEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            assertEquals(3, items.findById(original.getId()).orElseThrow().getCompletedQuantity());
        } finally { executor.shutdownNow(); }
    }

    @Test void invalidBatchRollsBackAndNewArrivalsRemainPending() {
        var working = seed(3, OrderItemStatus.IN_PROGRESS);
        var arrival = seed(2, OrderItemStatus.PENDING);
        var batch = KdsServiceTest.request("COMPLETE", working, 3);
        batch.setItems(List.of(batch.getItems().get(0), KdsServiceTest.request("COMPLETE", arrival, 2).getItems().get(0)));
        assertThrows(RuntimeException.class, () -> service.prepare(batch, null));
        assertEquals(0, items.findById(working.getId()).orElseThrow().getCompletedQuantity());
        service.prepare(KdsServiceTest.request("COMPLETE", working, 3), null);
        assertEquals(OrderItemStatus.PENDING, items.findById(arrival.getId()).orElseThrow().getStatus());
        assertEquals(0, items.findById(arrival.getId()).orElseThrow().getStartedQuantity());
    }

    @Test void queueRetainsOnlyUnfinishedWorkAcrossMidnight() {
        var pending = seed(2, OrderItemStatus.PENDING);
        var cancelled = seed(2, OrderItemStatus.CANCELLED);
        tx().executeWithoutResult(tx -> {
            em.createQuery("update OrderItem i set i.createdAt = :yesterday where i.id in :ids")
                    .setParameter("yesterday", LocalDateTime.now().minusDays(2))
                    .setParameter("ids", List.of(pending.getId(), cancelled.getId())).executeUpdate();
        });
        var queue = service.getQueue();
        assertTrue(queue.stream().anyMatch(i -> i.getId().equals(pending.getId())));
        assertFalse(queue.stream().anyMatch(i -> i.getId().equals(cancelled.getId())));
    }

    @Test void workingQueueExcludesHistoryAndCancelledOrdersButIncludesPrepaidWork() {
        var done = seed(3, OrderItemStatus.DONE);
        var served = seed(2, OrderItemStatus.SERVED);
        var cancelled = seed(2, OrderItemStatus.CANCELLED);
        var prepaid = seed(1, OrderItemStatus.PENDING);
        var cancelledOrder = seed(1, OrderItemStatus.PENDING);
        var nonKitchen = seed(1, OrderItemStatus.PENDING);
        tx().executeWithoutResult(tx -> {
            items.findById(prepaid.getId()).orElseThrow().getOrder().setStatus(OrderStatus.COMPLETED);
            items.findById(cancelledOrder.getId()).orElseThrow().getOrder().setStatus(OrderStatus.CANCELLED);
            items.findById(nonKitchen.getId()).orElseThrow().getProduct().getCategory().setName("Khác");
        });
        var ids = service.getQueue().stream().map(OrderItem::getId).toList();
        assertTrue(ids.contains(prepaid.getId()));
        for (var excluded : List.of(done, served, cancelled, cancelledOrder, nonKitchen)) assertFalse(ids.contains(excluded.getId()));
    }

    @Test void completedLineLeavesQueueAndHistoryFiltersStatusAndOrderCode() {
        var working = seed(5, OrderItemStatus.IN_PROGRESS);
        var today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        service.prepare(KdsServiceTest.request("COMPLETE", working, 5), null);
        assertFalse(service.getQueue().stream().anyMatch(i -> i.getId().equals(working.getId())));
        String orderCode = "#" + working.getOrder().getId();
        var history = service.getHistory(today, today, "DONE", orderCode, 0, 20);
        assertEquals(1, history.getTotalElements());
        assertEquals(working.getId(), history.getContent().get(0).getId());
        var completed = items.findById(working.getId()).orElseThrow();
        service.prepare(KdsServiceTest.request("SERVE", completed, 5), null);
        assertEquals(0, service.getHistory(today, today, "DONE", orderCode, 0, 20).getTotalElements());
        assertEquals(1, service.getHistory(today, today, "SERVED", orderCode, 0, 20).getTotalElements());
    }

    @Test void historyUsesDateBoundariesAndPaginationAndNeverReturnsActiveWork() {
        var first = seed(1, OrderItemStatus.DONE);
        var second = seed(1, OrderItemStatus.CANCELLED);
        var active = seed(1, OrderItemStatus.PENDING);
        LocalDate date = LocalDate.of(2024, 6, 9);
        tx().executeWithoutResult(tx -> {
            em.createQuery("update OrderItem i set i.createdAt = :time, i.updatedAt = :time where i.id in :ids")
                    .setParameter("time", date.atTime(23, 59)).setParameter("ids", List.of(first.getId(), second.getId(), active.getId())).executeUpdate();
        });
        var page = service.getHistory(date, date, "", "Cam", 0, 1);
        assertEquals(2, page.getTotalElements()); assertEquals(2, page.getTotalPages());
        assertEquals(second.getId(), page.getContent().get(0).getId());
        assertEquals(first.getId(), service.getHistory(date, date, "", "Cam", 1, 1).getContent().get(0).getId());
        assertEquals(0, service.getHistory(date.plusDays(1), date.plusDays(1), "", "", 0, 20).getTotalElements());
        assertThrows(com.bomcoffee.pos.common.exception.BusinessException.class,
                () -> service.getHistory(date, date, "PENDING", "", 0, 20));
        assertThrows(com.bomcoffee.pos.common.exception.BusinessException.class,
                () -> service.getHistory(date.plusDays(1), date, "", "", 0, 20));
    }
}
