package com.bomcoffee.pos.config;

import com.bomcoffee.pos.auth.CustomUserDetailsService;
import com.bomcoffee.pos.auth.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final CustomUserDetailsService userDetailsService;
    private final JwtAuthenticationFilter jwtAuthFilter;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder());
        return new ProviderManager(provider);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(SecurityConfig::isQrStreamErrorDispatch).permitAll()
                        // Public endpoints
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers("/ws/**").permitAll()
                        .requestMatchers("/api/v1/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/tables/public/qr/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/tables/public/table/**").permitAll()
                        .requestMatchers("/api/v1/public/qr/**").permitAll()
                        .requestMatchers(HttpMethod.PUT, "/api/v1/qr/settings").hasRole("ADMIN")
                        .requestMatchers("/api/v1/qr/**").hasAnyRole("ADMIN", "WAITER", "CASHIER")
                        // Admin-only endpoints
                        .requestMatchers(HttpMethod.POST, "/api/v1/products/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/products/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/products/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/toppings/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/toppings/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/toppings/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/reports/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/billiard-pricing/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/users/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/uploads/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/tables/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/tables/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/tables/**").hasRole("ADMIN")
                        // All other endpoints require authentication
                        .anyRequest().authenticated()
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write(
                                    "{\"success\":false,\"message\":\"Phiên đăng nhập hết hạn hoặc không hợp lệ\",\"errorCode\":\"UNAUTHORIZED\"}"
                            );
                        })
                )
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    private static boolean isQrStreamErrorDispatch(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        if (!(contextPath + "/api/v1/public/qr/events").equals(request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI))) {
            return false;
        }
        // Tomcat includes the error page when the SSE response has already started.
        return switch (request.getDispatcherType()) {
            case ERROR -> (contextPath + "/error").equals(request.getRequestURI());
            case INCLUDE -> (contextPath + "/error").equals(request.getAttribute(RequestDispatcher.INCLUDE_REQUEST_URI));
            default -> false;
        };
    }
}
