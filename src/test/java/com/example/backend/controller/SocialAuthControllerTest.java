package com.example.backend.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.entity.UserEntity;
import com.example.backend.security.JwtUtil;
import com.example.backend.service.DailyMetricsService;
import com.example.backend.service.SocialOAuthService;
import com.example.backend.service.SocialOAuthService.StandardUser;
import com.example.backend.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan.Filter;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        controllers = SocialAuthController.class,
        excludeFilters = {
                @Filter(type = FilterType.ASSIGNABLE_TYPE, classes = {
                        com.example.backend.security.JwtAuthenticationFilter.class,
                        com.example.backend.security.SecurityConfig.class,
                        com.example.backend.security.CustomUserDetailsService.class
                })
        }
)
@AutoConfigureMockMvc(addFilters = true)
@Import(TestSecurityConfig.class)
@DisplayName("SocialAuthController 테스트")
class SocialAuthControllerTest {
    
    private static final String BASE_URL = "/api/auth/social";
    
    @Autowired
    MockMvc mockMvc;
    
    @Autowired
    ObjectMapper objectMapper;
    
    @Autowired
    SocialAuthController socialAuthController;
    
    @MockitoBean
    SocialOAuthService socialOAuthService;
    
    @MockitoBean
    UserService userService;
    
    @MockitoBean
    JwtUtil jwtUtil;
    
    @MockitoBean
    DailyMetricsService dailyMetricsService;
    
    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(
                socialAuthController,
                "successRedirectBase",
                "http://localhost:3000/auth/success?provider="
        );
        ReflectionTestUtils.setField(
                socialAuthController,
                "errorRedirectBase",
                "http://localhost:3000/auth/error?provider="
        );
    }
    
    @Test
    @DisplayName("GET /{provider}/login → 302 + Location, 접속자 수 증가")
    void login_redirect_ok() throws Exception {
        String provider = "google";
        String authorizeUrl = "https://accounts.google.com/auth?dummy=1";
        
        given(socialOAuthService.buildAuthorizationUrl(provider)).willReturn(authorizeUrl);
        
        mockMvc.perform(get(BASE_URL + "/{provider}/login", provider))
                .andExpect(status().isFound())
                .andExpect(header().string(HttpHeaders.LOCATION, authorizeUrl));
        
        then(socialOAuthService).should().buildAuthorizationUrl(provider);
        then(dailyMetricsService).should().increaseUserCount();
    }
    
    @Test
    @DisplayName("GET /{provider}/callback (성공) → 302 + Location(success) + JWT 쿠키")
    void callback_success() throws Exception {
        String provider = "google";
        String code = "auth-code";
        String accessToken = "access-token";
        String email = "user@example.com";
        String nickname = "사용자";
        String jwt = "jwt-token";
        
        given(socialOAuthService.exchangeCodeForAccessToken(provider, code))
                .willReturn(accessToken);
        given(socialOAuthService.fetchRawUserInfo(provider, accessToken))
                .willReturn(Map.of("email", email, "name", nickname));
        given(socialOAuthService.extractStandardUser(eq(provider), any(Map.class)))
                .willReturn(new StandardUser(email, nickname));
        given(userService.findOrCreateSocialUser(email, nickname, provider))
                .willReturn(UserEntity.builder().email(email).build());
        given(jwtUtil.generateToken(email)).willReturn(jwt);
        
        var result = mockMvc.perform(get(BASE_URL + "/{provider}/callback", provider)
                        .param("code", code))
                .andExpect(status().isFound())
                .andExpect(header().string(
                        HttpHeaders.LOCATION,
                        "http://localhost:3000/auth/success?provider=" + provider
                ))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("jwt=" + jwt)))
                .andReturn();
        
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        org.assertj.core.api.Assertions.assertThat(setCookie)
                .contains("HttpOnly")
                .contains("Secure")
                .contains("SameSite=None")
                .contains("Path=/");
        
        then(socialOAuthService).should().exchangeCodeForAccessToken(provider, code);
        then(socialOAuthService).should().fetchRawUserInfo(provider, accessToken);
        then(socialOAuthService).should().extractStandardUser(eq(provider), any(Map.class));
        then(userService).should().findOrCreateSocialUser(email, nickname, provider);
        then(jwtUtil).should().generateToken(email);
    }
    
    @Test
    @DisplayName("GET /{provider}/callback (예외) → 302 + Location(error), 쿠키 없음")
    void callback_failure_redirect_error() throws Exception {
        String provider = "google";
        String code = "bad-code";
        
        given(socialOAuthService.exchangeCodeForAccessToken(provider, code))
                .willThrow(new RuntimeException("fail"));
        
        var result = mockMvc.perform(get(BASE_URL + "/{provider}/callback", provider)
                        .param("code", code))
                .andExpect(status().isFound())
                .andExpect(header().string(
                        HttpHeaders.LOCATION,
                        "http://localhost:3000/auth/error?provider=" + provider
                ))
                .andReturn();
        
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        org.assertj.core.api.Assertions.assertThat(setCookie).isNull();
        
        then(socialOAuthService).should().exchangeCodeForAccessToken(provider, code);
        then(socialOAuthService).shouldHaveNoMoreInteractions();
        then(userService).shouldHaveNoInteractions();
        then(jwtUtil).shouldHaveNoInteractions();
    }
}
