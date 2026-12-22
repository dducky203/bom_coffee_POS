package com.bomcoffee.pos.auth;

import com.bomcoffee.pos.auth.AuthDtos.LoginRequest;
import com.bomcoffee.pos.auth.AuthDtos.LoginResponse;
import com.bomcoffee.pos.auth.AuthDtos.UserInfo;
import com.bomcoffee.pos.common.response.ApiResponse;
import com.bomcoffee.pos.user.entity.User;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(ApiResponse.success(authService.login(request), "Đăng nhập thành công"));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserInfo>> me(@AuthenticationPrincipal User user) {
        if (user == null) {
            return ResponseEntity.status(401).body(ApiResponse.error("Chưa đăng nhập", "UNAUTHORIZED"));
        }
        return ResponseEntity.ok(ApiResponse.success(authService.getUserInfo(user)));
    }

}
