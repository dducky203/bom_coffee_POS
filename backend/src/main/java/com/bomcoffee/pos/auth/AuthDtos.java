package com.bomcoffee.pos.auth;

import jakarta.validation.constraints.NotBlank;

public final class AuthDtos {
    private AuthDtos() {}

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {}
    public record LoginResponse(String token, Long userId, String username, String fullName, String role) {}
    public record UserInfo(Long id, String username, String fullName, String role) {}
}
