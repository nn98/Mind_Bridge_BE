package com.example.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.given;

import com.example.backend.config.properties.OAuthProperties;
import com.example.backend.service.SocialOAuthService.StandardUser;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

@ExtendWith(MockitoExtension.class)
@DisplayName("SocialOAuthService 테스트")
class SocialOAuthServiceTest {
    
    @Mock
    RestTemplate restTemplate;
    
    @Mock
    OAuthProperties oAuthProps;
    
    @InjectMocks
    SocialOAuthService socialOAuthService;
    
    @Nested
    @DisplayName("fetchRawUserInfo")
    class FetchRawUserInfoTest {
        
        @Test
        @DisplayName("google - 200 OK + body → Map 반환")
        void google_ok() {
            Map<String, Object> body = Map.of("email", "user@example.com", "name", "User");
            ResponseEntity<Map> response = new ResponseEntity<>(body, HttpStatus.OK);
            
            given(restTemplate.exchange(
                    anyString(),
                    any(HttpMethod.class),
                    any(HttpEntity.class),
                    eq(Map.class)
            )).willReturn(response);
            
            Map<String, Object> result = socialOAuthService.fetchRawUserInfo("google", "token");
            
            assertThat(result.get("email")).isEqualTo("user@example.com");
            assertThat(result.get("name")).isEqualTo("User");
        }
        
        @Test
        @DisplayName("google - 실패 상태코드 → RuntimeException")
        void google_fail_status() {
            ResponseEntity<Map> response = new ResponseEntity<>(null, HttpStatus.BAD_REQUEST);
            
            given(restTemplate.exchange(
                    anyString(),
                    any(HttpMethod.class),
                    any(HttpEntity.class),
                    eq(Map.class)
            )).willReturn(response);
            
            assertThatThrownBy(() -> socialOAuthService.fetchRawUserInfo("google", "token"))
                    .isInstanceOf(RuntimeException.class);
        }
        
        @Test
        @DisplayName("kakao - 200 OK + body → Map 반환")
        void kakao_ok() {
            Map<String, Object> body = Map.of("id", 12345L);
            ResponseEntity<Map> response = new ResponseEntity<>(body, HttpStatus.OK);
            
            given(restTemplate.exchange(
                    anyString(),
                    any(HttpMethod.class),
                    any(HttpEntity.class),
                    eq(Map.class)
            )).willReturn(response);
            
            Map<String, Object> result = socialOAuthService.fetchRawUserInfo("kakao", "token");
            
            assertThat(result.get("id")).isEqualTo(12345L);
        }
        
        @Test
        @DisplayName("kakao - 실패 상태코드 → RuntimeException")
        void kakao_fail_status() {
            ResponseEntity<Map> response = new ResponseEntity<>(null, HttpStatus.INTERNAL_SERVER_ERROR);
            
            given(restTemplate.exchange(
                    anyString(),
                    any(HttpMethod.class),
                    any(HttpEntity.class),
                    eq(Map.class)
            )).willReturn(response);
            
            assertThatThrownBy(() -> socialOAuthService.fetchRawUserInfo("kakao", "token"))
                    .isInstanceOf(RuntimeException.class);
        }
    }
    
    @Nested
    @DisplayName("extractStandardUser")
    class ExtractStandardUserTest {
        
        @Test
        @DisplayName("google - email/name 정상 추출")
        void google_ok() {
            Map<String, Object> raw = Map.of(
                    "email", "user@example.com",
                    "name", "User"
            );
            
            StandardUser user = socialOAuthService.extractStandardUser("google", raw);
            
            assertThat(user.email()).isEqualTo("user@example.com");
            assertThat(user.nickname()).isEqualTo("User");
        }
        
        @Test
        @DisplayName("google - email 없음 → 예외")
        void google_missing_email() {
            Map<String, Object> raw = Map.of("name", "User");
            
            assertThatThrownBy(() -> socialOAuthService.extractStandardUser("google", raw))
                    .isInstanceOf(RuntimeException.class);
        }
        
        @Test
        @DisplayName("kakao - email/nickname 정상 추출")
        void kakao_ok() {
            Map<String, Object> kakaoAccount = Map.of("email", "user@example.com");
            Map<String, Object> props = Map.of("nickname", "닉네임");
            Map<String, Object> raw = Map.of(
                    "kakao_account", kakaoAccount,
                    "properties", props
            );
            
            StandardUser user = socialOAuthService.extractStandardUser("kakao", raw);
            
            assertThat(user.email()).isEqualTo("user@example.com");
            assertThat(user.nickname()).isEqualTo("닉네임");
        }
        
        @Test
        @DisplayName("kakao - kakao_account 없거나 email 없음 → 예외")
        void kakao_missing_email() {
            Map<String, Object> raw = Map.of();
            
            assertThatThrownBy(() -> socialOAuthService.extractStandardUser("kakao", raw))
                    .isInstanceOf(RuntimeException.class);
        }
    }
}
