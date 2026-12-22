package com.bomcoffee.pos.qr;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "qr_service_requests")
@Getter @Setter
public class QrServiceRequest {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "session_id", nullable = false)
    private Long sessionId;
    @Column(nullable = false, length = 32)
    private String type;
    @Column(nullable = false, length = 20)
    private String status = "PENDING";
    @Column(length = 500)
    private String note;
    @Column(name = "created_at")
    private LocalDateTime createdAt;
    @Column(name = "handled_at")
    private LocalDateTime handledAt;
}
