package com.bomcoffee.pos.qr;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "table_sessions")
@Getter @Setter
public class TableSession {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "table_id", nullable = false)
    private Long tableId;
    @Column(name = "order_id")
    private Long orderId;
    @Column(name = "access_token", nullable = false, unique = true, length = 64)
    private String accessToken;
    @Column(nullable = false, length = 24)
    private String status;
    @Column(name = "opened_at")
    private LocalDateTime openedAt;
    @Column(name = "closed_at")
    private LocalDateTime closedAt;
    @Column(name = "pin_hash", length = 64)
    private String pinHash;
    @Column(name = "pin_salt", length = 64)
    private String pinSalt;
    @Column(name = "failed_joins", nullable = false)
    private int failedJoins;
    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;
    @Column(name = "token_issued_at")
    private LocalDateTime tokenIssuedAt;
    @Column(name = "opened_by") private Long openedBy;
    @Column(name = "closed_by") private Long closedBy;
}
