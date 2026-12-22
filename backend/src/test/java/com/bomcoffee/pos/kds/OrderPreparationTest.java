package com.bomcoffee.pos.kds;

import com.bomcoffee.pos.billiard.repository.BilliardSessionRepository;
import com.bomcoffee.pos.common.enums.*;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.notification.NotificationService;
import com.bomcoffee.pos.order.controller.OrderController.AddItemRequest;
import com.bomcoffee.pos.order.controller.OrderController.SubmitOrderRequest;
import com.bomcoffee.pos.order.entity.*;
import com.bomcoffee.pos.order.repository.*;
import com.bomcoffee.pos.order.service.impl.OrderServiceImpl;
import com.bomcoffee.pos.payment.service.PaymentService;
import com.bomcoffee.pos.product.entity.Product;
import com.bomcoffee.pos.product.repository.*;
import com.bomcoffee.pos.qr.QrSessionLifecycleService;
import com.bomcoffee.pos.table.entity.RestaurantTable;
import com.bomcoffee.pos.table.repository.TableRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderPreparationTest {
    @Mock OrderRepository orders;
    @Mock OrderItemRepository items;
    @Mock TableRepository tables;
    @Mock ProductRepository products;
    @Mock ToppingRepository toppings;
    @Mock NotificationService notifications;
    @Mock PaymentService payments;
    @Mock BilliardSessionRepository billiard;
    @Mock JdbcTemplate jdbc;
    @Mock QrSessionLifecycleService qrSessions;
    @InjectMocks OrderServiceImpl service;

    private OrderItem existing(OrderItemStatus status) {
        var item = KdsServiceTest.item(1, 5, status);
        var table = new RestaurantTable(); table.setId(1L); table.setName("Bàn 1"); item.getOrder().setTable(table);
        when(orders.findByIdWithItems(101L)).thenReturn(Optional.of(item.getOrder()));
        return item;
    }

    @Test void pendingQuantityEditPreservesLineAndRecalculatesBill() {
        var item = existing(OrderItemStatus.PENDING);
        service.updateQuantity(101L, 1L, 2, 0L, null);
        assertEquals(2, item.getQuantity()); assertEquals(0, item.getStartedQuantity());
        assertEquals(BigDecimal.valueOf(20), item.getOrder().getTotalAmount());
        assertEquals(1, item.getOrder().getItems().size());
        verify(notifications).broadcastKdsUpdate(any());
    }

    @Test void startedOrStaleLineCannotBeEdited() {
        var item = existing(OrderItemStatus.PENDING);
        item.setStartedQuantity(2);
        assertThrows(BusinessException.class, () -> service.updateQuantity(101L, 1L, 2, 0L, null));
        item.setVersion(2);
        assertThrows(ObjectOptimisticLockingFailureException.class, () -> service.updateQuantity(101L, 1L, 2, 0L, null));
        assertEquals(5, item.getQuantity());
    }

    @Test void cancellationRetainsLegacyProgressAndRejectsStaleConfirmation() {
        var item = existing(OrderItemStatus.DONE);
        assertThrows(ObjectOptimisticLockingFailureException.class, () -> service.cancelItem(101L, 1L, 2L, null));
        service.cancelItem(101L, 1L, 0L, null);
        assertEquals(5, item.getCompletedQuantity()); assertEquals(5, item.getStartedQuantity());
        assertEquals(OrderItemStatus.CANCELLED, item.getStatus());
    }

    @Test void laterKitchenAdditionKeepsItsOwnLineAndRecipeFields() {
        var existing = existing(OrderItemStatus.IN_PROGRESS);
        Product product = existing.getProduct(); product.setBasePrice(BigDecimal.TEN);
        when(products.findByIdIn(any())).thenReturn(List.of(product));
        when(items.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        AddItemRequest request = new AddItemRequest(); request.setProductId(1L); request.setQuantity(2);
        request.setSize("L"); request.setTemperature("HOT"); request.setSugarPercent(0); request.setIcePercent(0);
        var added = service.addItemToOrder(101L, request, null);
        assertEquals(2, existing.getOrder().getItems().size()); assertEquals(5, existing.getQuantity());
        assertEquals(OrderItemStatus.IN_PROGRESS, existing.getStatus());
        assertEquals(OrderItemStatus.IN_PROGRESS, added.getStatus()); assertEquals(2, added.getStartedQuantity());
        assertEquals(0, added.getCompletedQuantity()); assertEquals(0, added.getServedQuantity());
        assertEquals("L", added.getSize()); assertEquals("HOT", added.getTemperature()); assertEquals(0, added.getSugarPercent());
        assertTrue(added.getNote().contains("Nóng"));
    }

    @Test void payNowUsesPrepaymentInsteadOfTableReturnCheckout() {
        var existing = existing(OrderItemStatus.IN_PROGRESS);
        when(jdbc.queryForList("SELECT id FROM restaurant_tables WHERE id=? FOR UPDATE", 1L)).thenReturn(List.of(Map.of("id", 1L)));
        when(tables.findById(1L)).thenReturn(Optional.of(existing.getOrder().getTable()));
        when(orders.findByTableIdAndStatusWithItems(1L, OrderStatus.OPEN)).thenReturn(Optional.of(existing.getOrder()));
        existing.getProduct().setBasePrice(BigDecimal.TEN);
        when(products.findByIdIn(any())).thenReturn(List.of(existing.getProduct()));
        when(items.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var line = new AddItemRequest(); line.setProductId(1L); line.setQuantity(2);
        var request = new SubmitOrderRequest(); request.setTableId(1L); request.setItems(List.of(line));
        request.setPayNow(true); request.setMethod(PaymentMethod.CASH);
        service.submitOrder(request, null);
        verify(payments).prepay(eq(101L), any(), isNull());
        verify(payments, never()).checkout(anyLong(), any(), any());
    }
}
