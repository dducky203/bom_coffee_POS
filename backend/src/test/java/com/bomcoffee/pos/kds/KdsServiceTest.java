package com.bomcoffee.pos.kds;

import com.bomcoffee.pos.common.enums.*;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.kds.dto.PreparationRequest;
import com.bomcoffee.pos.kds.service.impl.KdsServiceImpl;
import com.bomcoffee.pos.notification.NotificationService;
import com.bomcoffee.pos.order.entity.*;
import com.bomcoffee.pos.order.repository.*;
import com.bomcoffee.pos.product.entity.Product;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KdsServiceTest {
    @Mock OrderItemRepository items;
    @Mock OrderRepository orders;
    @Mock NotificationService notifications;
    @Mock OrderItemStatusLogRepository logs;
    @InjectMocks KdsServiceImpl service;

    static OrderItem item(long id, int quantity, OrderItemStatus status) {
        Order order = new Order(); order.setId(id + 100);
        Product product = new Product(); product.setId(1L); product.setName("Cam");
        OrderItem item = new OrderItem(); item.setId(id); item.setOrder(order); item.setProduct(product);
        item.setQuantity(quantity); item.setStatus(status); item.setUnitPrice(BigDecimal.TEN);
        order.getItems().add(item);
        return item;
    }

    static PreparationRequest request(String action, OrderItem item, int quantity) {
        PreparationRequest request = new PreparationRequest(); request.setAction(action);
        PreparationRequest.Allocation allocation = new PreparationRequest.Allocation();
        allocation.setItemId(item.getId()); allocation.setQuantity(quantity); allocation.setExpectedVersion(item.getVersion());
        request.setItems(List.of(allocation)); return request;
    }

    @Test void completesThreeOfFiveWithoutChangingOriginalLineOrOrder() {
        OrderItem item = item(1, 5, OrderItemStatus.IN_PROGRESS);
        when(items.findByIdIn(any())).thenReturn(List.of(item));
        service.prepare(request("COMPLETE", item, 3), null);
        assertEquals(5, item.getQuantity()); assertEquals(5, item.getStartedQuantity());
        assertEquals(3, item.getCompletedQuantity()); assertEquals(0, item.getServedQuantity());
        assertEquals(OrderItemStatus.IN_PROGRESS, item.getStatus()); assertEquals(OrderStatus.OPEN, item.getOrder().getStatus());
        assertEquals(1, item.getOrder().getItems().size());
        verify(logs).save(argThat(log -> "COMPLETE: 3".equals(log.getNote())));
    }

    @Test void rejectsStaleVersionAndDoesNotNotify() {
        OrderItem item = item(1, 5, OrderItemStatus.IN_PROGRESS);
        var request = request("COMPLETE", item, 3); item.setVersion(1);
        when(items.findByIdIn(any())).thenReturn(List.of(item));
        assertThrows(ObjectOptimisticLockingFailureException.class, () -> service.prepare(request, null));
        assertEquals(0, item.getCompletedQuantity()); verifyNoInteractions(notifications, logs);
    }

    @Test void wholeBatchIsValidatedBeforeAnyChanges() {
        var first = item(1, 2, OrderItemStatus.IN_PROGRESS); var second = item(2, 3, OrderItemStatus.PENDING);
        var request = request("COMPLETE", first, 2);
        request.setItems(List.of(request.getItems().get(0), request("COMPLETE", second, 1).getItems().get(0)));
        when(items.findByIdIn(any())).thenReturn(List.of(first, second));
        assertThrows(BusinessException.class, () -> service.prepare(request, null));
        assertEquals(0, first.getCompletedQuantity()); verify(items, never()).saveAllAndFlush(any());
    }

    @Test void cannotCompletePendingArrivalsAndLegacyShortcutCannotBypassIt() {
        var item = item(1, 2, OrderItemStatus.PENDING);
        when(items.findByIdIn(any())).thenReturn(List.of(item));
        assertThrows(BusinessException.class, () -> service.prepare(request("COMPLETE", item, 1), null));
        assertThrows(BusinessException.class, () -> service.updateStatuses(List.of(1L), "DONE"));
        assertEquals(OrderItemStatus.PENDING, item.getStatus());
    }

    @Test void deliveryConfirmsCompletionWithoutKitchenClicksAndRejectsDuplicateServing() {
        var item = item(1, 5, OrderItemStatus.IN_PROGRESS);
        item.setStartedQuantity(5); item.setCompletedQuantity(0); item.setServedQuantity(0);
        when(items.findByIdIn(any())).thenReturn(List.of(item));
        service.prepare(request("SERVE", item, 3), null);
        assertEquals(3, item.getCompletedQuantity()); assertEquals(5, item.getStartedQuantity());
        assertEquals(3, item.getServedQuantity()); assertEquals(OrderItemStatus.IN_PROGRESS, item.getStatus());
        assertThrows(BusinessException.class, () -> service.prepare(request("SERVE", item, 3), null));
        service.prepare(request("SERVE", item, 2), null);
        assertEquals(OrderItemStatus.SERVED, item.getStatus()); assertEquals(5, item.getCompletedQuantity());
        assertThrows(BusinessException.class, () -> service.prepare(request("SERVE", item, 1), null));
    }

    @Test void deliveryAlsoHandlesLegacyPendingRowsWithoutReceivingInKds() {
        var item = item(1, 2, OrderItemStatus.PENDING);
        when(items.findByIdIn(any())).thenReturn(List.of(item));
        service.prepare(request("SERVE", item, 2), null);
        assertEquals(OrderItemStatus.SERVED, item.getStatus());
        assertEquals(2, item.getStartedQuantity()); assertEquals(2, item.getCompletedQuantity());
        assertEquals(2, item.getServedQuantity()); assertEquals(OrderStatus.OPEN, item.getOrder().getStatus());
    }

    @Test void rejectsDuplicateIdsAndNonPositiveOrExcessQuantity() {
        var item = item(1, 5, OrderItemStatus.IN_PROGRESS);
        var duplicate = request("COMPLETE", item, 1);
        duplicate.setItems(List.of(duplicate.getItems().get(0), duplicate.getItems().get(0)));
        assertThrows(BusinessException.class, () -> service.prepare(duplicate, null));
        when(items.findByIdIn(any())).thenReturn(List.of(item));
        for (int count : new int[] {0, -1, 6}) assertThrows(BusinessException.class, () -> service.prepare(request("COMPLETE", item, count), null));
    }

    @Test void cancelledOrdersAndCancelledItemsCannotBePrepared() {
        var item = item(1, 5, OrderItemStatus.PENDING);
        when(items.findByIdIn(any())).thenReturn(List.of(item));
        item.getOrder().setStatus(OrderStatus.CANCELLED);
        assertThrows(BusinessException.class, () -> service.prepare(request("START", item, 5), null));
        item.getOrder().setStatus(OrderStatus.OPEN); item.setStatus(OrderItemStatus.CANCELLED);
        assertThrows(BusinessException.class, () -> service.prepare(request("START", item, 5), null));
    }

    @Test void cancellingPreparedLinePreservesProgressAndRecalculatesOnlyItsOrder() {
        var item = item(1, 5, OrderItemStatus.DONE);
        when(items.findByIdIn(any())).thenReturn(List.of(item));
        when(orders.findByIdWithItems(101L)).thenReturn(Optional.of(item.getOrder()));
        service.prepare(request("CANCEL", item, 5), null);
        assertEquals(5, item.getCompletedQuantity()); assertEquals(OrderItemStatus.CANCELLED, item.getStatus());
        assertEquals(0, BigDecimal.ZERO.compareTo(item.getOrder().getTotalAmount()));
        verify(orders).findByIdWithItems(101L);
    }

    @Test void allowsPrepaidOrderPreparationButDoesNotCancelPaidInvoices() {
        var item = item(1, 2, OrderItemStatus.PENDING); item.getOrder().setStatus(OrderStatus.COMPLETED);
        when(items.findByIdIn(any())).thenReturn(List.of(item));
        service.prepare(request("START", item, 2), null);
        assertEquals(OrderItemStatus.IN_PROGRESS, item.getStatus());
        assertThrows(BusinessException.class, () -> service.prepare(request("CANCEL", item, 2), null));
    }
}
