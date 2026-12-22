package com.bomcoffee.pos.table.controller;

import com.bomcoffee.pos.common.response.ApiResponse;
import com.bomcoffee.pos.table.entity.RestaurantTable;
import com.bomcoffee.pos.table.entity.Zone;
import com.bomcoffee.pos.table.service.TableService;
import com.bomcoffee.pos.common.enums.TableStatus;
import com.bomcoffee.pos.common.enums.TableType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/tables")
@RequiredArgsConstructor
public class TableController {

    private final TableService tableService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<RestaurantTable>>> getAll(
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return ResponseEntity.ok(ApiResponse.success(tableService.getAllTables(includeInactive)));
    }

    @GetMapping("/zones")
    public ResponseEntity<ApiResponse<List<Zone>>> getZones() {
        return ResponseEntity.ok(ApiResponse.success(tableService.getAllZones()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<RestaurantTable>> getById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(tableService.getTableById(id)));
    }

    @GetMapping("/public/qr/{token}")
    public ResponseEntity<ApiResponse<PublicQrTable>> resolveQr(@PathVariable String token) {
        RestaurantTable table = tableService.getTableByQrToken(token);
        return ResponseEntity.ok(ApiResponse.success(new PublicQrTable(table.getId(), table.getName(), table.getType(), table.getStatus(), table.getQrToken())));
    }

    /** Public table slug used by printed QR links: /table-1, /table-2, ... . */
    @GetMapping("/public/table/{id}")
    public ResponseEntity<ApiResponse<PublicQrTable>> resolveTableSlug(@PathVariable Long id) {
        RestaurantTable table = tableService.getTableById(id);
        if (!table.isActive() || Boolean.FALSE.equals(table.getQrEnabled())) {
            throw new com.bomcoffee.pos.common.exception.BusinessException("Mã QR của bàn đang tạm ngừng hoạt động", "QR_DISABLED");
        }
        return ResponseEntity.ok(ApiResponse.success(new PublicQrTable(table.getId(), table.getName(), table.getType(), table.getStatus(), table.getQrToken())));
    }

    @PostMapping("/{id}/qr/regenerate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<RestaurantTable>> regenerateQr(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(tableService.regenerateQrToken(id), "Đã tạo mã QR mới"));
    }

    @PatchMapping("/{id}/qr")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<RestaurantTable>> setQrEnabled(@PathVariable Long id, @RequestBody QrEnabledRequest request) {
        return ResponseEntity.ok(ApiResponse.success(tableService.setQrEnabled(id, request.isEnabled()), "Đã cập nhật trạng thái QR"));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<RestaurantTable>> create(@Valid @RequestBody TableRequest req) {
        return ResponseEntity.ok(ApiResponse.success(tableService.createTable(req), "Tạo bàn thành công"));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<RestaurantTable>> update(
            @PathVariable Long id,
            @Valid @RequestBody TableRequest req) {
        return ResponseEntity.ok(ApiResponse.success(tableService.updateTable(id, req), "Cập nhật bàn thành công"));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        tableService.deactivateTable(id);
        return ResponseEntity.ok(ApiResponse.success(null, "Đã ẩn bàn thành công"));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<RestaurantTable>> updateStatus(
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        RestaurantTable table = tableService.updateTableStatus(id, body);
        return ResponseEntity.ok(ApiResponse.success(table, "Cập nhật trạng thái bàn thành công"));
    }

    @Data
    public static class QrEnabledRequest { private boolean enabled; }

    @lombok.Value
    public static class PublicQrTable { Long id; String name; TableType type; TableStatus status; String qrToken; }

    @Data
    public static class TableRequest {
        @NotBlank(message = "Tên bàn không được để trống")
        @Size(max = 50)
        private String name;

        @NotBlank(message = "Loại bàn không được để trống")
        private String type;

        private Long zoneId;
        private Integer capacity;
        private Boolean active;
    }
}
