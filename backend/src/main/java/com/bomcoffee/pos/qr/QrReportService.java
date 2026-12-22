package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class QrReportService {
    private final QrReportRepository reports;

    @Transactional(readOnly = true)
    public Map<String, Object> report(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new BusinessException("Khoảng ngày không hợp lệ", "INVALID_DATE_RANGE");
        }
        return reports.getSummary(Timestamp.valueOf(from.atStartOfDay()), Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
    }
}
