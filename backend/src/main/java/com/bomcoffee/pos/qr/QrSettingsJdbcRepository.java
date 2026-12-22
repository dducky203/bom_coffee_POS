package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.qr.QrOrderingDtos.SettingsRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class QrSettingsJdbcRepository {
    private final JdbcTemplate jdbc;

    public Optional<Map<String, Object>> findSettings() {
        return jdbc.queryForList("""
                SELECT enabled,auto_confirm,sound_enabled,allow_reorder,show_total,allow_staff_call,
                       allow_payment_request,max_lines,max_quantity,max_request_amount,
                       min_seconds_between_requests,session_token_hours
                FROM qr_ordering_settings WHERE id=1
                """).stream().findFirst();
    }

    public void updateSettings(SettingsRequest request) {
        jdbc.update("""
                UPDATE qr_ordering_settings SET enabled=?,auto_confirm=?,sound_enabled=?,allow_reorder=TRUE,
                    show_total=?,allow_staff_call=?,allow_payment_request=?,max_lines=?,max_quantity=?,
                    max_request_amount=?,min_seconds_between_requests=?,session_token_hours=?,updated_at=NOW(6)
                WHERE id=1
                """, request.enabled(), request.autoConfirm(), request.soundEnabled(), request.showTotal(),
                request.allowStaffCall(), request.allowPaymentRequest(), request.maxLines(), request.maxQuantity(),
                request.maxRequestAmount(), request.minSecondsBetweenRequests(), request.sessionTokenHours());
    }
}
