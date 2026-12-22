package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.common.response.ApiResponse;
import com.bomcoffee.pos.qr.QrOrderingDtos.ConfirmRequest;
import com.bomcoffee.pos.qr.QrOrderingDtos.Creation;
import com.bomcoffee.pos.qr.QrOrderingDtos.HelpRequest;
import com.bomcoffee.pos.qr.QrOrderingDtos.OrderAnnouncement;
import com.bomcoffee.pos.qr.QrOrderingDtos.RejectRequest;
import com.bomcoffee.pos.qr.QrOrderingDtos.SessionInfo;
import com.bomcoffee.pos.qr.QrOrderingDtos.SettingsRequest;
import com.bomcoffee.pos.qr.QrOrderingDtos.SubmitRequest;
import com.bomcoffee.pos.qr.dto.QrPublicSessionResponse;
import com.bomcoffee.pos.user.entity.User;
import com.fasterxml.jackson.core.JsonProcessingException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class QrOrderingController {
    private final QrVisitService visits;
    private final QrOrderingService orders;
    private final QrPublicSessionService publicSessionService;
    private final QrSettingsService settings;
    private final QrReportService reports;

    @PostMapping("/public/qr/{qrToken}/join")
    public ResponseEntity<ApiResponse<SessionInfo>> join(@PathVariable String qrToken) {
        return ResponseEntity.ok(ApiResponse.success(visits.join(qrToken)));
    }

    @PostMapping("/public/qr/tables/{tableId}/join")
    public ResponseEntity<ApiResponse<SessionInfo>> joinTable(@PathVariable Long tableId,
            @RequestParam(required = false) Long expectedSessionId) {
        return ResponseEntity.ok(ApiResponse.success(visits.joinTable(tableId, expectedSessionId)));
    }

    @GetMapping("/public/qr/menu")
    public ResponseEntity<ApiResponse<Map<String, Object>>> menu(@RequestHeader("X-QR-Session") String accessToken) {
        return ResponseEntity.ok(ApiResponse.success(visits.menu(accessToken)));
    }

    @GetMapping(value = "/public/qr/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@RequestHeader("X-QR-Session") String accessToken) {
        return visits.events(accessToken);
    }

    @GetMapping("/public/qr/session")
    public ResponseEntity<ApiResponse<QrPublicSessionResponse>> publicSession(@RequestHeader("X-QR-Session") String accessToken) {
        return ResponseEntity.ok(ApiResponse.success(publicSessionService.getPublicSession(accessToken)));
    }

    @PostMapping("/public/qr/order-requests")
    public ResponseEntity<ApiResponse<Map<String, Object>>> submit(@RequestHeader("X-QR-Session") String accessToken, @Valid @RequestBody SubmitRequest body) throws JsonProcessingException {
        return created(orders.submit(accessToken, body), "Đã gửi yêu cầu gọi món");
    }

    @PostMapping("/qr/tables/{tableId}/sessions")
    public ResponseEntity<ApiResponse<SessionInfo>> open(@PathVariable Long tableId, @AuthenticationPrincipal User user) {
        return created(visits.open(tableId, user), "Đã mở phiên QR");
    }

    @PostMapping("/qr/tables/{tableId}/sessions/pin")
    public ResponseEntity<ApiResponse<Map<String, String>>> resetPin(@PathVariable Long tableId) {
        return ResponseEntity.ok(ApiResponse.success(visits.resetPin(tableId), "Đã tạo PIN mới"));
    }

    @GetMapping("/qr/requests")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> pending() throws JsonProcessingException {
        return ResponseEntity.ok(ApiResponse.success(orders.pending()));
    }

    @GetMapping("/qr/requests/announcements")
    public ResponseEntity<ApiResponse<List<OrderAnnouncement>>> recentAnnouncements() {
        return ResponseEntity.ok(ApiResponse.success(orders.recentAnnouncements()));
    }

    @GetMapping("/qr/sessions/active")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> activeSessions() {
        return ResponseEntity.ok(ApiResponse.success(visits.activeSessions()));
    }

    @GetMapping("/qr/requests/history")
    public ResponseEntity<ApiResponse<Map<String, Object>>> requestHistory(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long tableId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) throws JsonProcessingException {
        return ResponseEntity.ok(ApiResponse.success(orders.requestHistory(status, tableId, from, to, page, size)));
    }

    @PostMapping("/qr/tables/{tableId}/sessions/reopen")
    public ResponseEntity<ApiResponse<Void>> reopen(@PathVariable Long tableId) {
        visits.reopen(tableId);
        return ResponseEntity.ok(ApiResponse.success(null, "Đã mở lại gọi món QR"));
    }

    @PostMapping("/qr/tables/{tableId}/sessions/close")
    public ResponseEntity<ApiResponse<Void>> close(@PathVariable Long tableId, @AuthenticationPrincipal User user) {
        visits.close(tableId, user);
        return ResponseEntity.ok(ApiResponse.success(null, "Đã đóng phiên QR"));
    }

    @PostMapping("/qr/requests/{id}/confirm")
    public ResponseEntity<ApiResponse<Map<String, Object>>> confirm(@PathVariable Long id, @RequestBody(required = false) ConfirmRequest request, @AuthenticationPrincipal User user) throws JsonProcessingException {
        return ResponseEntity.ok(ApiResponse.success(orders.confirm(id, request, user), "Đã xác nhận món"));
    }

    @PostMapping("/qr/requests/{id}/reject")
    public ResponseEntity<ApiResponse<Map<String, Object>>> reject(@PathVariable Long id, @Valid @RequestBody RejectRequest body, @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.success(orders.reject(id, body, user), "Đã từ chối yêu cầu"));
    }

    @PostMapping("/public/qr/help")
    public ResponseEntity<ApiResponse<Map<String, Object>>> help(@RequestHeader("X-QR-Session") String accessToken, @Valid @RequestBody HelpRequest body) {
        return created(orders.help(accessToken, body), "Đã gửi yêu cầu");
    }

    @GetMapping("/qr/help")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> pendingHelp() {
        return ResponseEntity.ok(ApiResponse.success(orders.pendingHelp()));
    }

    @PostMapping("/qr/help/{id}/complete")
    public ResponseEntity<ApiResponse<Void>> completeHelp(@PathVariable Long id) {
        orders.completeHelp(id);
        return ResponseEntity.ok(ApiResponse.success(null, "Đã xử lý"));
    }

    @PostMapping("/qr/help/{id}/acknowledge")
    public ResponseEntity<ApiResponse<Void>> acknowledgeHelp(@PathVariable Long id) {
        orders.acknowledgeHelp(id);
        return ResponseEntity.ok(ApiResponse.success(null, "Đã tiếp nhận"));
    }

    @GetMapping("/qr/settings")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSettings() {
        return ResponseEntity.ok(ApiResponse.success(settings.settings()));
    }

    @PutMapping("/qr/settings")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateSettings(@RequestBody SettingsRequest request) {
        return ResponseEntity.ok(ApiResponse.success(settings.updateSettings(request), "Đã cập nhật cấu hình QR"));
    }

    @GetMapping("/reports/qr")
    public ResponseEntity<ApiResponse<Map<String, Object>>> report(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success(reports.report(from, to)));
    }

    private <T> ResponseEntity<ApiResponse<T>> created(Creation<T> result, String message) {
        return ResponseEntity.ok(result.created() ? ApiResponse.success(result.data(), message) : ApiResponse.success(result.data()));
    }
}
