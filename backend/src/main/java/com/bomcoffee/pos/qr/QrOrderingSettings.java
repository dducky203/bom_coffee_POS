package com.bomcoffee.pos.qr;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

@Entity
@Table(name = "qr_ordering_settings")
@Getter @Setter
public class QrOrderingSettings {
    @Id
    private Byte id;
    @Column(nullable = false)
    private boolean enabled = true;
    @Column(name = "auto_confirm", nullable = false)
    private boolean autoConfirm;
    @Column(name = "sound_enabled", nullable = false) private boolean soundEnabled = true;
    @Column(name = "allow_reorder", nullable = false) private boolean allowReorder = true;
    @Column(name = "show_total", nullable = false) private boolean showTotal = true;
    @Column(name = "allow_staff_call", nullable = false) private boolean allowStaffCall = true;
    @Column(name = "allow_payment_request", nullable = false) private boolean allowPaymentRequest = true;
    @Column(name = "max_lines", nullable = false) private int maxLines = 30;
    @Column(name = "max_quantity", nullable = false) private int maxQuantity = 20;
    @Column(name = "max_request_amount", nullable = false, precision = 12, scale = 2) private BigDecimal maxRequestAmount = new BigDecimal("3000000");
    @Column(name = "min_seconds_between_requests", nullable = false) private int minSecondsBetweenRequests = 0;
    @Column(name = "session_token_hours", nullable = false) private int sessionTokenHours = 12;
}
