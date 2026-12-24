package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.category.entity.Category;
import com.bomcoffee.pos.category.service.impl.CategoryServiceImpl;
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
import com.bomcoffee.pos.product.entity.Topping;
import com.bomcoffee.pos.product.controller.ProductController.ProductRequest;
import com.bomcoffee.pos.product.entity.ProductOptionGroup;
import com.bomcoffee.pos.product.entity.ProductOptionGroup.Choice;
import com.bomcoffee.pos.product.service.impl.ProductServiceImpl;
import com.bomcoffee.pos.product.service.impl.ToppingServiceImpl;
import com.bomcoffee.pos.qr.QrOrderingDtos.ConfirmRequest;
import com.bomcoffee.pos.qr.QrOrderingDtos.HelpRequest;
import com.bomcoffee.pos.qr.QrOrderingDtos.SubmitRequest;
import com.bomcoffee.pos.table.entity.RestaurantTable;
import com.bomcoffee.pos.table.service.TableService;
import com.bomcoffee.pos.upload.CloudinaryService;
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
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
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
        QrSessionLifecycleService.class, QrSessionLifecycleRepository.class, ProductServiceImpl.class, QrCatalogUsage.class,
        CategoryServiceImpl.class, ToppingServiceImpl.class})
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
    @Autowired ProductServiceImpl catalog;
    @Autowired CategoryServiceImpl categories;
    @Autowired ToppingServiceImpl toppings;
    @MockBean TableService tables;
    @MockBean PaymentService payments;
    @MockBean NotificationService notifications;
    @MockBean CloudinaryService cloudinary;

    @Test void visibilityCanBeRestoredWithoutChangingCatalogDetails() {
        var category = new Category();
        category.setName("Đồ uống thử");
        category.setSortOrder(7);
        em.persist(category);

        var product = new Product();
        product.setName("Món thử");
        product.setCategory(category);
        product.setBasePrice(new BigDecimal("25000"));
        product.setImageUrl("/images/logo.png");
        product.setSoldOut(true);
        em.persist(product);

        var topping = new Topping();
        topping.setName("Topping thử");
        topping.setExtraPrice(new BigDecimal("5000"));
        em.persist(topping);

        categories.setActive(category.getId(), false);
        catalog.setActive(product.getId(), false);
        toppings.setActive(topping.getId(), false);
        em.flush();
        em.clear();

        assertFalse(em.find(Category.class, category.getId()).isActive());
        assertFalse(em.find(Product.class, product.getId()).isActive());
        assertFalse(em.find(Topping.class, topping.getId()).isActive());

        categories.setActive(category.getId(), true);
        catalog.setActive(product.getId(), true);
        toppings.setActive(topping.getId(), true);
        em.flush();
        em.clear();

        var restoredCategory = em.find(Category.class, category.getId());
        var restoredProduct = em.find(Product.class, product.getId());
        var restoredTopping = em.find(Topping.class, topping.getId());
        assertTrue(restoredCategory.isActive());
        assertTrue(restoredProduct.isActive());
        assertTrue(restoredTopping.isActive());
        assertEquals(7, restoredCategory.getSortOrder());
        assertEquals("/images/logo.png", restoredProduct.getImageUrl());
        assertTrue(restoredProduct.isSoldOut());
        assertEquals(0, new BigDecimal("5000").compareTo(restoredTopping.getExtraPrice()));
    }

    @Test void permanentDeletionRemovesUnusedEntriesAndKeepsCategoriesWithProducts() {
        var category = new Category(); category.setName("Danh mục thử"); em.persist(category);
        var product = new Product(); product.setName("Món thử"); product.setCategory(category);
        product.setBasePrice(new BigDecimal("25000")); product.setActive(false); em.persist(product);
        var topping = new Topping(); topping.setName("Topping thử"); topping.setExtraPrice(BigDecimal.ZERO);
        em.persist(topping);
        em.flush();

        assertEquals("CATALOG_ENTRY_IN_USE", assertThrows(BusinessException.class,
                () -> categories.deleteCategoryPermanently(category.getId())).getErrorCode());
        catalog.deleteProductPermanently(product.getId());
        categories.deleteCategoryPermanently(category.getId());
        toppings.deletePermanently(topping.getId());
        em.clear();
        assertNull(em.find(Product.class, product.getId()));
        assertNull(em.find(Category.class, category.getId()));
        assertNull(em.find(Topping.class, topping.getId()));
    }

    @Test void permanentDeletionProtectsQrRequestsAndRetainsToppingsOnExistingOrders() throws Exception {
        var category = new Category(); category.setName("Trà"); em.persist(category);
        var product = new Product(); product.setName("Trà mơ"); product.setCategory(category);
        product.setBasePrice(new BigDecimal("20000")); em.persist(product);
        var legacyProduct = new Product(); legacyProduct.setName("Trà cũ"); legacyProduct.setCategory(category);
        legacyProduct.setBasePrice(new BigDecimal("20000")); em.persist(legacyProduct);
        var topping = new Topping(); topping.setName("Thạch mơ"); topping.setExtraPrice(new BigDecimal("5000"));
        em.persist(topping);
        var table = new RestaurantTable(); table.setName("Bàn thử xóa món"); table.setType(TableType.DRINK);
        table.setQrToken("catalog-deletion-test"); em.persist(table); em.flush();
        when(tables.getTableById(table.getId())).thenReturn(table);
        var visit = qr.joinTable(table.getId(), null).getBody().getData();

        var line = new AddItemRequest(); line.setProductId(product.getId()); line.setToppingIds(List.of(topping.getId()));
        var submitted = qr.submit(visit.accessToken(), new SubmitRequest("deletion-check", List.of(line))).getBody().getData();
        var legacy = new QrOrderRequest(); legacy.setIdempotencyKey("legacy-deletion-check"); legacy.setSessionId(visit.id());
        legacy.setStatus("REJECTED"); legacy.setItemsJson(objectMapper.writeValueAsString(List.of(Map.of("productId", legacyProduct.getId(), "quantity", 1))));
        em.persist(legacy); em.flush();

        assertEquals("CATALOG_ENTRY_IN_USE", assertThrows(BusinessException.class,
                () -> catalog.deleteProductPermanently(product.getId())).getErrorCode());
        assertEquals("CATALOG_ENTRY_IN_USE", assertThrows(BusinessException.class,
                () -> catalog.deleteProductPermanently(legacyProduct.getId())).getErrorCode());
        assertEquals("CATALOG_ENTRY_IN_USE", assertThrows(BusinessException.class,
                () -> toppings.deletePermanently(topping.getId())).getErrorCode());

        qr.confirm(((Number) submitted.get("id")).longValue(), null, null);
        toppings.deletePermanently(topping.getId());
        assertEquals("CATALOG_ENTRY_IN_USE", assertThrows(BusinessException.class,
                () -> catalog.deleteProductPermanently(product.getId())).getErrorCode());
        var purchased = qr.publicSession(visit.accessToken()).getBody().getData().items().getFirst();
        assertEquals(new BigDecimal("25000.00"), purchased.unitPrice());
        assertTrue(purchased.note().contains("Thạch mơ"));
        assertNull(em.find(Topping.class, topping.getId()));
    }

    @Test void configuredOptionsAreRequiredAtBothEntryPointsAndQrKeepsTheOriginalLabels() throws Exception {
        var category = new Category(); category.setName("Trà sữa"); em.persist(category);
        var table = new RestaurantTable(); table.setName("Bàn thử lựa chọn"); table.setType(TableType.DRINK);
        table.setQrToken("same-price-options"); em.persist(table);
        var create = new ProductRequest();
        create.setCategoryId(category.getId());
        create.setName("Trà sữa");
        create.setBasePrice(new BigDecimal("30000"));
        create.setOptionGroup(new ProductOptionGroup("Loại kem", List.of(
                new Choice(null, "Kem cheese"), new Choice(null, "Kem muối"), new Choice(null, "Không kem"))));
        Long productId = catalog.createProduct(create).getId();
        em.flush();
        em.clear();
        when(tables.getTableById(table.getId())).thenReturn(table);

        var visit = qr.joinTable(table.getId(), null).getBody().getData();
        var options = catalog.getProductById(productId).getOptionGroup();
        var menu = objectMapper.valueToTree(qr.menu(visit.accessToken()).getBody().getData());
        assertEquals("Loại kem", menu.path("products").get(0).path("optionGroup").path("label").asText());
        assertEquals(options.choices().getFirst().id(), menu.path("products").get(0).path("optionGroup").path("choices").get(0).path("id").asText());

        var missing = new AddItemRequest(); missing.setProductId(productId);
        assertEquals("INVALID_PRODUCT_OPTION", assertThrows(BusinessException.class,
                () -> qr.submit(visit.accessToken(), new SubmitRequest("missing-option", List.of(missing)))).getErrorCode());
        var lines = options.choices().stream().map(choice -> {
            var line = new AddItemRequest(); line.setProductId(productId); line.setOptionId(choice.id());
            return line;
        }).toList();
        var body = new SubmitRequest("valid-options", lines);
        var submitted = qr.submit(visit.accessToken(), body).getBody().getData();
        Long orderId = qr.publicSession(visit.accessToken()).getBody().getData().session().orderId();
        assertEquals(List.of("Kem cheese", "Kem muối", "Không kem"),
                qr.pending().getBody().getData().getFirst().get("option_labels"));
        assertEquals("INVALID_PRODUCT_OPTION", assertThrows(BusinessException.class,
                () -> orders.addItemToOrder(orderId, missing, null)).getErrorCode());
        assertEquals("Kem muối", orders.addItemToOrder(orderId, lines.get(1), null).getOptionLabel());

        var update = new ProductRequest();
        update.setOptionGroup(new ProductOptionGroup("Loại kem", List.of(
                new Choice(options.choices().get(1).id(), "Kem muối mới"), options.choices().get(2))));
        catalog.updateProduct(productId, update);
        assertEquals(submitted.get("id"), qr.submit(visit.accessToken(), body).getBody().getData().get("id"));
        qr.confirm(((Number) submitted.get("id")).longValue(), null, null);
        em.flush();

        var served = qr.publicSession(visit.accessToken()).getBody().getData();
        assertEquals(List.of("Kem muối", "Kem cheese", "Kem muối", "Không kem"),
                served.items().stream().map(item -> item.optionLabel()).toList());
        assertEquals(0, new BigDecimal("120000").compareTo(served.total()));
        assertEquals("Kem muối mới", orders.addItemToOrder(orderId, lines.get(1), null).getOptionLabel());
    }

    @Test void abandoningOrderRejectsRequestsAndNextGuestStartsAnEmptyVisit() throws Exception {
        var table = new RestaurantTable();
        table.setName("Bàn khách mới");
        table.setType(TableType.DRINK);
        table.setQrToken("abandoned-table");
        em.persist(table);
        em.flush();
        when(tables.getTableById(table.getId())).thenReturn(table);

        var first = qr.joinTable(table.getId(), null).getBody().getData();
        var category = new Category(); category.setName("Đồ uống"); em.persist(category);
        var drink = new Product(); drink.setName("Nước ép"); drink.setCategory(category);
        drink.setBasePrice(BigDecimal.TEN); em.persist(drink); em.flush();
        var line = new AddItemRequest(); line.setProductId(drink.getId());
        qr.submit(first.accessToken(), new SubmitRequest("abandoned-request", List.of(line)));
        Long firstOrderId = qr.publicSession(first.accessToken()).getBody().getData().session().orderId();
        orders.cancelOrder(firstOrderId, null);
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
        assertNull(next.orderId());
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
        assertNull(opened.orderId());
        assertEquals(TableStatus.EMPTY, table.getStatus());
        assertEquals(opened.id(), reopened.id());
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM table_sessions WHERE table_id=?", Integer.class, table.getId()));
    }

    @Test void legacyIdleQrTableReturnsToEmptyAndCanStillSubmit() throws Exception {
        var table = new RestaurantTable(); table.setName("Bàn quét QR cũ"); table.setType(TableType.DRINK);
        table.setQrToken("qr-legacy-idle"); table.setStatus(TableStatus.SERVING); em.persist(table);
        when(tables.getTableById(table.getId())).thenReturn(table);
        var order = new Order(); order.setTable(table); em.persist(order);
        var visit = new TableSession(); visit.setTableId(table.getId()); visit.setOrderId(order.getId());
        visit.setAccessToken("c".repeat(64)); visit.setStatus("ACTIVE"); em.persist(visit);
        var category = new Category(); category.setName("Nước uống"); em.persist(category);
        var drink = new Product(); drink.setCategory(category); drink.setName("Nước suối");
        drink.setBasePrice(BigDecimal.TEN); em.persist(drink);
        em.flush();

        var migration = new ClassPathResource("db/migration/V17__reset_tables_with_only_an_idle_qr_visit.sql");
        db.execute(migration.getContentAsString(StandardCharsets.UTF_8));
        em.refresh(table);
        assertEquals(TableStatus.EMPTY, table.getStatus());
        assertEquals(visit.getId(), qr.joinTable(table.getId(), null).getBody().getData().id());

        var line = new AddItemRequest(); line.setProductId(drink.getId());
        qr.submit(visit.getAccessToken(), new SubmitRequest("legacy-qr-order", List.of(line)));
        assertEquals(TableStatus.SERVING, table.getStatus());
        assertEquals(order.getId(), qr.publicSession(visit.getAccessToken()).getBody().getData().session().orderId());
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM orders WHERE table_id=?", Integer.class, table.getId()));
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
        Long orderId = qr.publicSession(visit.accessToken()).getBody().getData().session().orderId();
        qr.confirm(((Number) first.get("id")).longValue(), null, null);
        var delivered = items.findByOrderId(orderId).getFirst();
        delivered.setStartedQuantity(1);
        delivered.setCompletedQuantity(1);
        delivered.setServedQuantity(1);
        delivered.refreshPreparationStatus();
        em.flush();

        qr.help(visit.accessToken(), new HelpRequest("PAYMENT", null));
        db.update("""
                UPDATE qr_service_requests SET created_at=TIMESTAMPADD(SECOND, -125, NOW(6)) WHERE session_id=?
                """, visit.id());
        var pendingHelp = qr.pendingHelp().getBody().getData().getFirst();
        assertEquals(table.getId(), ((Number) pendingHelp.get("table_id")).longValue());
        long helpWait = ((Number) pendingHelp.get("wait_seconds")).longValue();
        assertTrue(helpWait >= 125 && helpWait < 135, "Unexpected help wait: " + helpWait);
        var second = qr.submit(visit.accessToken(), new SubmitRequest("second-round", List.of(line))).getBody().getData();
        assertEquals("PENDING", second.get("status"));
        var pendingOrder = qr.pending().getBody().getData().getFirst();
        assertTrue(((Number) pendingOrder.get("wait_seconds")).longValue() < 60);
        assertEquals(visit.id(), qr.joinTable(table.getId(), null).getBody().getData().id());
        assertEquals("ACTIVE", db.queryForObject("SELECT status FROM table_sessions WHERE id=?", String.class, visit.id()));

        // A payment request saved by the old flow must also allow staff to approve another round.
        db.update("UPDATE table_sessions SET status='PAYMENT_REQUESTED' WHERE id=?", visit.id());
        qr.confirm(((Number) second.get("id")).longValue(), null, null);
        assertEquals(2, items.findByOrderId(orderId).size());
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
        em.flush();
        var session = qr.joinTable(table.getId(), null).getBody().getData();
        assertNull(session.orderId());
        assertEquals(TableStatus.EMPTY, table.getStatus());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM orders", Integer.class));
        qr.help(session.accessToken(), new HelpRequest("CALL_STAFF", null));
        assertEquals(TableStatus.EMPTY, table.getStatus());

        var line = new AddItemRequest(); line.setProductId(product.getId()); line.setQuantity(2);
        var body = new SubmitRequest("retry-key", List.of(line));
        Map<String, Object> first = qr.submit(session.accessToken(), body).getBody().getData();
        var current = qr.publicSession(session.accessToken()).getBody().getData();
        Long orderId = current.session().orderId();
        assertNotNull(orderId);
        assertEquals("SERVING", current.session().tableStatus());
        assertEquals(TableStatus.SERVING, table.getStatus());
        Map<String, Object> retry = qr.submit(session.accessToken(), body).getBody().getData();
        assertEquals(first.get("id"), retry.get("id"));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM qr_order_requests", Integer.class));
        var next = qr.submit(session.accessToken(), new SubmitRequest("same-table-key", List.of(line))).getBody().getData();
        assertEquals(2, qr.pending().getBody().getData().size());
        assertEquals(List.of(new QrOrderingDtos.OrderAnnouncement(
                ((Number) first.get("id")).longValue(), "Bàn 1")), qr.recentAnnouncements().getBody().getData());
        assertEquals(0, items.count());
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM orders", Integer.class));
        assertEquals(0, db.queryForObject("SELECT final_amount FROM orders WHERE id=?", BigDecimal.class, orderId).compareTo(BigDecimal.ZERO));

        Long requestId = ((Number) first.get("id")).longValue();
        qr.confirm(requestId, new ConfirmRequest(List.of(0), null), user);
        em.flush(); em.clear();
        var accepted = items.findAll();
        assertEquals(1, accepted.size());
        assertEquals(2, accepted.get(0).getQuantity());
        assertEquals("CUSTOMER_QR", accepted.get(0).getSource());
        assertEquals(0, db.queryForObject("SELECT final_amount FROM orders WHERE id=?", BigDecimal.class, orderId).compareTo(new BigDecimal("40000")));
        assertThrows(RuntimeException.class, () -> qr.confirm(requestId, null, user));
        assertEquals(1, items.count());
        assertEquals(1, qr.pending().getBody().getData().size());
        qr.reject(((Number) next.get("id")).longValue(), new QrOrderingDtos.RejectRequest("Khách đổi ý"), user);
        assertTrue(qr.pending().getBody().getData().isEmpty());

        var settings = new QrOrderingSettings(); settings.setId((byte) 1); settings.setEnabled(true);
        settings.setAutoConfirm(true); em.persist(settings); em.flush();
        var automatic = qr.submit(session.accessToken(), new SubmitRequest("auto-key", List.of(line))).getBody().getData();
        assertEquals("CONFIRMED", automatic.get("status"));
        assertEquals(List.of(
                new QrOrderingDtos.OrderAnnouncement(((Number) automatic.get("id")).longValue(), "Bàn 1"),
                new QrOrderingDtos.OrderAnnouncement(requestId, "Bàn 1")
        ), qr.recentAnnouncements().getBody().getData());
        assertEquals(2, items.count());
        assertEquals(0, db.queryForObject("SELECT final_amount FROM orders WHERE id=?", BigDecimal.class, orderId).compareTo(new BigDecimal("80000")));
        settings.setEnabled(false); em.flush();
        assertThrows(RuntimeException.class, () -> qr.submit(session.accessToken(), new SubmitRequest("disabled-key", List.of(line))));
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
