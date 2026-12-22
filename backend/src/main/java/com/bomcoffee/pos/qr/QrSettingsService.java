package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.qr.QrOrderingDtos.SettingsRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class QrSettingsService {
    private final QrSettingsJdbcRepository repository;

    public Map<String, Object> settings() {
        return repository.findSettings().orElseGet(() -> Map.ofEntries(
                Map.entry("enabled", true), Map.entry("auto_confirm", false), Map.entry("sound_enabled", true),
                Map.entry("allow_reorder", true), Map.entry("show_total", true), Map.entry("allow_staff_call", true),
                Map.entry("allow_payment_request", true), Map.entry("max_lines", 30), Map.entry("max_quantity", 20),
                Map.entry("max_request_amount", new BigDecimal("3000000")), Map.entry("min_seconds_between_requests", 0),
                Map.entry("session_token_hours", 12)));
    }

    static boolean enabled(Map<String, Object> settings, String key) {
        Object value = settings.get(key);
        return Boolean.TRUE.equals(value) || value instanceof Number number && number.intValue() == 1;
    }

    static int number(Map<String, Object> settings, String key) { return ((Number) settings.get(key)).intValue(); }

    @Transactional
    public Map<String, Object> updateSettings(SettingsRequest request) {
        if (request.maxLines() < 1 || request.maxLines() > 100 || request.maxQuantity() < 1 || request.maxQuantity() > 100
                || request.maxRequestAmount() == null || request.maxRequestAmount().signum() <= 0
                || request.maxRequestAmount().compareTo(new BigDecimal("100000000")) > 0
                || request.minSecondsBetweenRequests() < 0 || request.minSecondsBetweenRequests() > 300
                || request.sessionTokenHours() < 1 || request.sessionTokenHours() > 168)
            throw new BusinessException("Cấu hình QR không hợp lệ", "QR_INVALID_SETTINGS");
        repository.updateSettings(request);
        return settings();
    }
}
