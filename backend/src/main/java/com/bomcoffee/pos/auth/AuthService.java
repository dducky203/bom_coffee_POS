package com.bomcoffee.pos.auth;

import com.bomcoffee.pos.auth.AuthDtos.LoginRequest;
import com.bomcoffee.pos.auth.AuthDtos.LoginResponse;
import com.bomcoffee.pos.auth.AuthDtos.UserInfo;
import com.bomcoffee.pos.user.entity.User;
import com.bomcoffee.pos.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {
    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository users;

    public LoginResponse login(LoginRequest request) {
        var authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.username(), request.password()));
        var principal = (CustomUserDetailsService.AccountPrincipal) authentication.getPrincipal();
        User user = users.findById(principal.accountId()).filter(User::isActive)
                .orElseThrow(() -> new BadCredentialsException("Tài khoản không còn hoạt động"));
        String token = jwtTokenProvider.generateToken(user);
        return new LoginResponse(token, user.getId(), user.getUsername(), user.getFullName(), user.getRole().getName());
    }

    public UserInfo getUserInfo(User user) {
        return new UserInfo(user.getId(), user.getUsername(), user.getFullName(), user.getRole().getName());
    }
}
