package com.bomcoffee.pos.user;

import com.bomcoffee.pos.auth.JwtTokenProvider;
import com.bomcoffee.pos.common.enums.OrderStatus;
import com.bomcoffee.pos.common.enums.PaymentMethod;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.order.entity.Order;
import com.bomcoffee.pos.payment.entity.Payment;
import com.bomcoffee.pos.qr.QrOrderRequest;
import com.bomcoffee.pos.qr.TableSession;
import com.bomcoffee.pos.user.entity.Role;
import com.bomcoffee.pos.user.entity.User;
import com.bomcoffee.pos.user.repository.UserRepository;
import com.bomcoffee.pos.user.service.impl.UserServiceImpl;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(showSql = false, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.flyway.enabled=false",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "app.jwt.secret=" + UserDeletionTest.TEST_KEY, "app.jwt.expiration-ms=600000"
})
@Import({UserServiceImpl.class, JwtTokenProvider.class})
class UserDeletionTest {
    static final String TEST_KEY = "local-only-test-key-for-hard-deletion-accounts";

    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserServiceImpl service;
    @Autowired UserRepository users;
    @Autowired JwtTokenProvider tokens;
    @MockBean PasswordEncoder passwords;

    @Test
    void deletesCredentialsAndRetainsOrdersPaymentsAndQrRecords() {
        User admin = user("manager", "Quản lý", role("ADMIN"));
        Role cashier = role("CASHIER");
        User staff = user("former-staff", "Nhân viên cũ", cashier);
        Long staffId = staff.getId();
        var now = LocalDateTime.now();
        var amount = new BigDecimal("25000.00");
        Order order = Order.builder().staff(staff).status(OrderStatus.COMPLETED).closedAt(now).finalAmount(amount).build();
        em.persist(order);
        Payment payment = Payment.builder().order(order).cashier(staff).method(PaymentMethod.CASH).amount(amount).paidAt(now).build();
        em.persist(payment);
        var visit = new TableSession();
        visit.setTableId(1L);
        visit.setOrderId(order.getId());
        visit.setAccessToken("a".repeat(64));
        visit.setStatus("CLOSED");
        visit.setOpenedBy(staffId);
        visit.setClosedBy(staffId);
        em.persist(visit);
        var qr = new QrOrderRequest();
        qr.setSessionId(visit.getId());
        qr.setOrderId(order.getId());
        qr.setStatus("CONFIRMED");
        qr.setIdempotencyKey("fixture-delete-user");
        qr.setItemsJson("[]");
        qr.setReviewedBy(staffId);
        em.persist(qr);
        em.flush();
        jdbc.update("UPDATE users SET require_bound_token = NULL WHERE id = ?", staffId);
        em.clear();

        String bound = tokens.generateToken(staff);
        String legacy = Jwts.builder().subject(staff.getUsername())
                .expiration(new Date(System.currentTimeMillis() + 600000))
                .signWith(Keys.hmacShaKeyFor(TEST_KEY.getBytes(StandardCharsets.UTF_8))).compact();
        assertTrue(tokens.authenticate(bound).isPresent());
        assertTrue(tokens.authenticate(legacy).isPresent());

        service.deleteUser(staffId, admin);
        em.clear();

        assertFalse(users.existsById(staffId));
        Order savedOrder = em.find(Order.class, order.getId());
        assertNull(savedOrder.getStaff());
        assertEquals(staff.getFullName(), savedOrder.getStaffNameSnapshot());
        assertEquals(amount, savedOrder.getFinalAmount());
        Payment savedPayment = em.find(Payment.class, payment.getId());
        assertNull(savedPayment.getCashier());
        assertEquals(staff.getFullName(), savedPayment.getCashierNameSnapshot());
        assertEquals(amount, savedPayment.getAmount());
        assertNull(em.find(TableSession.class, visit.getId()).getOpenedBy());
        assertNull(em.find(TableSession.class, visit.getId()).getClosedBy());
        assertNull(em.find(QrOrderRequest.class, qr.getId()).getReviewedBy());
        assertTrue(tokens.authenticate(bound).isEmpty());
        assertTrue(tokens.authenticate(legacy).isEmpty());

        User replacement = user(staff.getUsername(), "Nhân viên mới", em.find(Role.class, cashier.getId()));
        assertTrue(tokens.authenticate(bound).isEmpty());
        assertTrue(tokens.authenticate(legacy).isEmpty());
        assertEquals(replacement.getId(), tokens.authenticate(tokens.generateToken(replacement)).orElseThrow().getId());
    }

    @Test
    void preventsSelfDeletionAndRejectsStaffWithoutAdministratorRights() {
        User admin = user("manager", "Quản lý", role("ADMIN"));
        User staff = user("staff", "Nhân viên", role("WAITER"));
        assertEquals("CANNOT_DELETE_SELF", assertThrows(BusinessException.class,
                () -> service.deleteUser(admin.getId(), admin)).getErrorCode());
        assertThrows(AccessDeniedException.class, () -> service.deleteUser(admin.getId(), staff));
        assertTrue(users.existsById(admin.getId()));
        assertTrue(users.existsById(staff.getId()));
    }

    private Role role(String name) {
        Role role = new Role();
        role.setName(name);
        em.persist(role);
        return role;
    }

    private User user(String username, String name, Role role) {
        User user = User.builder().username(username).fullName(name).role(role).passwordHash("fixture").active(true).build();
        em.persist(user);
        return user;
    }
}
