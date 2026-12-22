package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.category.entity.Category;
import com.bomcoffee.pos.common.enums.TableStatus;
import com.bomcoffee.pos.common.enums.TableType;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.notification.NotificationService;
import com.bomcoffee.pos.order.controller.OrderController.AddItemRequest;
import com.bomcoffee.pos.order.entity.Order;
import com.bomcoffee.pos.order.repository.OrderItemRepository;
import com.bomcoffee.pos.order.service.impl.OrderServiceImpl;
import com.bomcoffee.pos.payment.service.PaymentService;
import com.bomcoffee.pos.product.entity.Product;
import com.bomcoffee.pos.qr.QrOrderingDtos.ConfirmRequest;
import com.bomcoffee.pos.qr.QrOrderingDtos.HelpRequest;
import com.bomcoffee.pos.qr.QrOrderingDtos.SubmitRequest;
import com.bomcoffee.pos.table.entity.RestaurantTable;
import com.bomcoffee.pos.table.service.TableService;
import com.bomcoffee.pos.user.entity.Role;
import com.bomcoffee.pos.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:qrflow;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.flyway.enabled=false"
})
@Import({QrOrderingController.class, OrderServiceImpl.class, QrOrderingFlowTest.JsonConfig.class,
        QrPublicSessionService.class, QrPublicSessionReadRepository.class,
        QrOrderingService.class, QrVisitService.class, QrRequestJdbcRepository.class,
        QrSettingsService.class, QrSettingsJdbcRepository.class, QrReportService.class, QrReportRepository.class,
        QrSessionLifecycleService.class, QrSessionLifecycleRepository.class})
class QrOrderingFlowTest {
    @TestConfiguration
    static class JsonConfig {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper().findAndRegisterModules(); }
    }

    @Autowired EntityManager em;
    @Autowired JdbcTemplate db;
    @Autowired QrOrderingController qr;
    @Autowired OrderServiceImpl orders;
    @Autowired OrderItemRepository items;
    @Autowired ObjectMapper objectMapper;
    @MockBean TableService tables;
    @MockBean PaymentService payments;
    @MockBean NotificationService notifications;

    @Test void abandoningOrderRejectsRequestsAndNextGuestStartsAnEmptyVisit() throws Exception {
        var table = new RestaurantTable();
        table.setName("Bàn khách mới");
        table.setType(TableType.DRINK);
        table.setQrToken("abandoned-table");
        em.persist(table);
        em.flush();
        when(tables.getTableById(table.getId())).thenReturn(table);

        var first = qr.joinTable(table.getId(), null).getBody().getData();
        db.update("""
                INSERT INTO qr_order_requests(session_id,idempotency_key,status,items_json,estimated_total)
                VALUES (?, 'abandoned-request', 'PENDING', '[]', 100)
                """, first.id());
        orders.cancelOrder(first.orderId(), null);
        em.flush();

        assertEquals(TableStatus.EMPTY, table.getStatus());
        assertEquals("REJECTED", db.queryForObject("SELECT status FROM qr_order_requests WHERE session_id=?", String.class, first.id()));
        assertEquals("QR_SESSION_CLOSED",
                assertThrows(BusinessException.class, () -> qr.publicSession(first.accessToken())).getErrorCode());
        assertEquals("QR_SESSION_CLOSED",
                assertThrows(BusinessException.class, () -> qr.joinTable(table.getId(), first.id())).getErrorCode());
        assertEquals(TableStatus.EMPTY, table.getStatus());

        var next = qr.joinTable(table.getId(), null).getBody().getData();
        assertNotEquals(first.id(), next.id());
        assertNotEquals(first.orderId(), next.orderId());
        assertNotEquals(first.accessToken(), next.accessToken());
        var current = qr.publicSession(next.accessToken()).getBody().getData();
        assertEquals(List.of(), current.requests());
        assertEquals(List.of(), current.items());
    }

    @Test void openingSameTableAgainKeepsOneSessionAndDoesNotExposeCustomerCredential() {
        var table = new RestaurantTable(); table.setName("Bàn QR"); table.setType(TableType.DRINK);
        table.setQrToken("qr-open-token"); em.persist(table);
        when(tables.getTableById(table.getId())).thenReturn(table);
        var role = new Role(); role.setName("WAITER"); em.persist(role);
        var waiter = new User(); waiter.setRole(role); waiter.setUsername("qr-open-waiter");
        waiter.setPasswordHash("hash"); waiter.setFullName("Waiter"); em.persist(waiter);
        em.flush();

        var opened = qr.open(table.getId(), waiter).getBody().getData();
        var reopened = qr.open(table.getId(), waiter).getBody().getData();
        assertNull(opened.pin());
        assertNull(opened.accessToken());
        assertNull(reopened.accessToken());
        assertEquals(opened.id(), reopened.id());
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM table_sessions WHERE table_id=?", Integer.class, table.getId()));
    }

    @Test void guestsCanOrderAgainAfterServiceAndAfterRequestingPayment() throws Exception {
        var table = new RestaurantTable();
        table.setName("Bàn gọi thêm");
        table.setType(TableType.DRINK);
        table.setQrToken("qr-reorder");
        em.persist(table);
        var category = new Category();
        category.setName("Thức uống");
        em.persist(category);
        var product = new Product();
        product.setCategory(category);
        product.setName("Nước ép");
        product.setBasePrice(new BigDecimal("20000"));
        em.persist(product);
        var config = new QrOrderingSettings();
        config.setId((byte) 1);
        config.setAllowReorder(false);
        em.persist(config);
        em.flush();
        when(tables.getTableById(table.getId())).thenReturn(table);

        var visit = qr.joinTable(table.getId(), null).getBody().getData();
        var line = new AddItemRequest();
        line.setProductId(product.getId());
        line.setQuantity(1);
        var first = qr.submit(visit.accessToken(), new SubmitRequest("first-round", List.of(line))).getBody().getData();
        qr.confirm(((Number) first.get("id")).longValue(), null, null);
        var delivered = items.findByOrderId(visit.orderId()).getFirst();
        delivered.setStartedQuantity(1);
        delivered.setCompletedQuantity(1);
        delivered.setServedQuantity(1);
        delivered.refreshPreparationStatus();
        em.flush();

        qr.help(visit.accessToken(), new HelpRequest("PAYMENT", null));
        var second = qr.submit(visit.accessToken(), new SubmitRequest("second-round", List.of(line))).getBody().getData();
        assertEquals("PENDING", second.get("status"));
        assertEquals(visit.id(), qr.joinTable(table.getId(), null).getBody().getData().id());
        assertEquals("ACTIVE", db.queryForObject("SELECT status FROM table_sessions WHERE id=?", String.class, visit.id()));

        // A payment request saved by the old flow must also allow staff to approve another round.
        db.update("UPDATE table_sessions SET status='PAYMENT_REQUESTED' WHERE id=?", visit.id());
        qr.confirm(((Number) second.get("id")).longValue(), null, null);
        assertEquals(2, items.findByOrderId(visit.orderId()).size());
        assertEquals("QR_RETURN_TABLE_REQUIRED",
                assertThrows(BusinessException.class, () -> qr.close(table.getId(), null)).getErrorCode());
    }

    @Test void requestDoesNotBillUntilApprovalAndRetryDoesNotDuplicate() throws Exception {
        var category = new Category(); category.setName("Cà phê"); em.persist(category);
        var product = new Product(); product.setCategory(category); product.setName("Cà phê đen");
        product.setBasePrice(new BigDecimal("20000")); em.persist(product);
        var table = new RestaurantTable(); table.setName("Bàn 1"); table.setType(TableType.DRINK);
        table.setQrToken("qr-test-token"); em.persist(table);
        when(tables.getTableById(table.getId())).thenReturn(table);
        var role = new Role(); role.setName("ADMIN"); em.persist(role);
        var user = new User(); user.setRole(role); user.setUsername("test"); user.setPasswordHash("hash");
        user.setFullName("Test"); em.persist(user);
        var order = new Order(); order.setTable(table); em.persist(order);
        var session = new TableSession(); session.setTableId(table.getId()); session.setOrderId(order.getId());
        session.setAccessToken("a".repeat(64)); session.setStatus("ACTIVE"); em.persist(session);
        em.flush();

        var line = new AddItemRequest(); line.setProductId(product.getId()); line.setQuantity(2);
        var body = new SubmitRequest("retry-key", List.of(line));
        Map<String, Object> first = qr.submit(session.getAccessToken(), body).getBody().getData();
        Map<String, Object> retry = qr.submit(session.getAccessToken(), body).getBody().getData();
        assertEquals(first.get("id"), retry.get("id"));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM qr_order_requests", Integer.class));
        assertEquals(0, items.count());
        assertEquals(0, db.queryForObject("SELECT final_amount FROM orders WHERE id=?", BigDecimal.class, order.getId()).compareTo(BigDecimal.ZERO));

        Long requestId = ((Number) first.get("id")).longValue();
        qr.confirm(requestId, new ConfirmRequest(List.of(0), null), user);
        em.flush(); em.clear();
        var accepted = items.findAll();
        assertEquals(1, accepted.size());
        assertEquals(2, accepted.get(0).getQuantity());
        assertEquals("CUSTOMER_QR", accepted.get(0).getSource());
        assertEquals(0, db.queryForObject("SELECT final_amount FROM orders WHERE id=?", BigDecimal.class, order.getId()).compareTo(new BigDecimal("40000")));
        assertThrows(RuntimeException.class, () -> qr.confirm(requestId, null, user));
        assertEquals(1, items.count());

        var settings = new QrOrderingSettings(); settings.setId((byte) 1); settings.setEnabled(true);
        settings.setAutoConfirm(true); em.persist(settings); em.flush();
        var automatic = qr.submit(session.getAccessToken(), new SubmitRequest("auto-key", List.of(line))).getBody().getData();
        assertEquals("CONFIRMED", automatic.get("status"));
        assertEquals(2, items.count());
        assertEquals(0, db.queryForObject("SELECT final_amount FROM orders WHERE id=?", BigDecimal.class, order.getId()).compareTo(new BigDecimal("80000")));
        settings.setEnabled(false); em.flush();
        assertThrows(RuntimeException.class, () -> qr.submit(session.getAccessToken(), new SubmitRequest("disabled-key", List.of(line))));
        assertEquals(2, items.count());
    }

    @Test void partialApprovalUsesSelectedPriceSnapshotAndHistoryKeepsAllLines() throws Exception {
        var category = new Category(); category.setName("Đồ uống"); em.persist(category);
        var coffee = new Product(); coffee.setCategory(category); coffee.setName("Cà phê");
        coffee.setBasePrice(new BigDecimal("20000")); em.persist(coffee);
        var tea = new Product(); tea.setCategory(category); tea.setName("Trà");
        tea.setBasePrice(new BigDecimal("30000")); em.persist(tea);
        var table = new RestaurantTable(); table.setName("Bàn 2"); table.setType(TableType.DRINK);
        table.setQrToken("qr-partial-token"); em.persist(table);
        when(tables.getTableById(table.getId())).thenReturn(table);
        var role = new Role(); role.setName("WAITER"); em.persist(role);
        var waiter = new User(); waiter.setRole(role); waiter.setUsername("waiter");
        waiter.setPasswordHash("hash"); waiter.setFullName("Waiter"); em.persist(waiter);
        var order = new Order(); order.setTable(table); em.persist(order);
        var session = new TableSession(); session.setTableId(table.getId()); session.setOrderId(order.getId());
        session.setAccessToken("b".repeat(64)); session.setStatus("ACTIVE"); em.persist(session); em.flush();
        var first = new AddItemRequest(); first.setProductId(coffee.getId()); first.setQuantity(1);
        var second = new AddItemRequest(); second.setProductId(tea.getId()); second.setQuantity(1);
        var submitted = qr.submit(session.getAccessToken(), new SubmitRequest("partial-key", List.of(first, second))).getBody().getData();
        Long requestId = ((Number) submitted.get("id")).longValue();
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM qr_order_request_items WHERE request_id=?", Integer.class, requestId));
        tea.setBasePrice(new BigDecimal("35000")); em.flush();
        qr.confirm(requestId, new ConfirmRequest(List.of(0), "Trà không phục vụ"), waiter);
        assertEquals(1, items.count());
        assertEquals(0, db.queryForObject("SELECT final_amount FROM orders WHERE id=?", BigDecimal.class, order.getId()).compareTo(new BigDecimal("20000")));
        var history = qr.requestHistory("PARTIAL", table.getId(), null, null, 0, 20).getBody().getData();
        assertEquals(1L, history.get("total"));
        var row = ((List<Map<String, Object>>) history.get("items")).get(0);
        assertEquals("Trà không phục vụ", row.get("rejection_reason"));
        assertEquals(2, ((List<?>) row.get("unit_prices")).size());
        var publicSession = qr.publicSession(session.getAccessToken()).getBody().getData();
        var response = objectMapper.valueToTree(publicSession);
        assertTrue(response.at("/session/accessToken").isNull());
        assertEquals(coffee.getId().longValue(), response.at("/requests/0/items_json/0/productId").asLong());
        assertEquals(tea.getId().longValue(), response.at("/requests/0/items_json/1/productId").asLong());
        assertEquals(List.of(0), publicSession.requests().getFirst().acceptedIndexes());
        assertEquals(0, response.at("/requests/0/accepted_indexes/0").asInt(-1));
        assertEquals(30000, response.at("/requests/0/unit_prices/1").asInt());
        assertEquals(coffee.getName(), response.at("/items/0/product_name").asText());
        assertEquals(0, response.at("/items/0/completed_quantity").asInt(-1));

        var settings = new QrOrderingSettings();
        settings.setId((byte) 1);
        settings.setShowTotal(false);
        em.persist(settings);
        em.flush();
        var hidden = objectMapper.valueToTree(qr.publicSession(session.getAccessToken()).getBody().getData());
        assertEquals(objectMapper.createObjectNode(), hidden.get("billing"));
        assertEquals(0, hidden.path("total").asInt(-1));
        db.update("UPDATE table_sessions SET token_issued_at=? WHERE id=?", java.sql.Timestamp.valueOf(LocalDateTime.now().minusHours(13)), session.getId());
        em.refresh(session);
        assertThrows(RuntimeException.class, () -> qr.publicSession(session.getAccessToken()));
    }
}
