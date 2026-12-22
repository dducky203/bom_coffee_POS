package com.bomcoffee.pos.config;

import com.bomcoffee.pos.auth.CustomUserDetailsService;
import com.bomcoffee.pos.auth.JwtTokenProvider;
import com.bomcoffee.pos.user.repository.UserRepository;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.web.servlet.error.BasicErrorController;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BasicErrorController.class)
@Import(SecurityConfig.class)
class QrStreamSecurityTest {
    private static final String QR_EVENTS_PATH = "/api/v1/public/qr/events";

    @Autowired MockMvc mvc;
    @MockBean CustomUserDetailsService userDetails;
    @MockBean JwtTokenProvider jwt;
    @MockBean UserRepository users;

    @ParameterizedTest
    @EnumSource(value = DispatcherType.class, names = {"ERROR", "INCLUDE"})
    void onlyTheInternalQrStreamErrorDispatchCanReachTheErrorHandlerAnonymously(DispatcherType dispatcherType) throws Exception {
        String requestUri = dispatcherType == DispatcherType.INCLUDE ? QR_EVENTS_PATH : "/error";
        mvc.perform(get(requestUri).with(request -> {
            request.setDispatcherType(dispatcherType);
            request.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, QR_EVENTS_PATH);
            request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 500);
            if (dispatcherType == DispatcherType.INCLUDE) {
                request.setAttribute(RequestDispatcher.INCLUDE_REQUEST_URI, "/error");
            }
            return request;
        })).andExpect(status().isInternalServerError());

        mvc.perform(get("/error")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/qr/requests/announcements")).andExpect(status().isUnauthorized());
    }
}
