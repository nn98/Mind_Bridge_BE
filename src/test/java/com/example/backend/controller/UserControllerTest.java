package com.example.backend.controller;

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Optional;

import com.example.backend.common.error.ConflictException;
import com.example.backend.common.error.validation.ValidationErrorProcessor;
import com.example.backend.dto.user.AvailabilityType;
import com.example.backend.dto.user.Profile;
import com.example.backend.security.JwtUtil;
import com.example.backend.security.PIIMaskingUtils;
import com.example.backend.security.SecurityUtil;
import com.example.backend.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan.Filter;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
		controllers = UserController.class,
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
@EnableMethodSecurity(prePostEnabled = true)
@TestPropertySource(properties = {
		"spring.mvc.problemdetails.enabled=false"
})
@DisplayName("UserController 테스트")
class UserControllerTest {
	
	private static final String BASE_URL = "/api/users";
	
	@Autowired
	MockMvc mvc;
	
	@Autowired
	ObjectMapper objectMapper;
	
	@MockitoBean
	UserService userService;
	
	@MockitoBean
	SecurityUtil securityUtil;
	
	@MockitoBean
	JwtUtil jwtUtil;
	
	@MockitoBean
	PIIMaskingUtils piiMaskingUtils;
	
	@MockitoBean
	ValidationErrorProcessor validationErrorProcessor;
	
	@Test
	@DisplayName("POST /api/users/register → 201 Created + Profile(JSON)")
	void register_created() throws Exception {
		Profile profile = Profile.builder()
				.userId(1L)
				.email("kim@ex.com")
				.nickname("KIM")
				.build();
		given(userService.register(any())).willReturn(profile);
		
		mvc.perform(post(BASE_URL + "/register")
						.contentType(MediaType.APPLICATION_JSON)
						.accept(MediaType.APPLICATION_JSON)
						.content(validRegisterJson()))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/users/" + profile.getNickname()))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.email").value("kim@ex.com"))
				.andExpect(jsonPath("$.nickname").value("KIM"));
	}
	
	@Test
	@DisplayName("POST /api/users/register (유효성 실패) → 422 ProblemDetail")
	void register_validation_422() throws Exception {
		mvc.perform(post(BASE_URL + "/register")
						.contentType(MediaType.APPLICATION_JSON)
						.accept(MediaType.APPLICATION_PROBLEM_JSON)
						.content(invalidRegisterJson()))
				.andExpect(status().isUnprocessableEntity())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(422));
	}
	
	@Test
	@DisplayName("POST /api/users/register (Malformed JSON) → 400 Bad Request")
	void register_malformedJson_400() throws Exception {
		mvc.perform(post(BASE_URL + "/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"age\":\"xx\"}"))
				.andExpect(status().isBadRequest());
	}
	
	@Test
	@DisplayName("POST /api/users/register (Unsupported Media Type) → 415")
	void register_unsupportedMediaType_415() throws Exception {
		mvc.perform(post(BASE_URL + "/register")
						.content("email=kim@ex.com&password=x"))
				.andExpect(status().isUnsupportedMediaType());
	}
	
	@Test
	@DisplayName("POST /api/users/register (이메일 중복) → 409 Conflict")
	void register_conflict_email_409() throws Exception {
		willThrow(new ConflictException(
				"이미 사용중인 이메일입니다.", "DUPLICATE_EMAIL", "email"))
				.given(userService).register(any());
		
		mvc.perform(post(BASE_URL + "/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(validRegisterJson()))
				.andExpect(status().isConflict())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
	}
	
	@Test
	@DisplayName("POST /api/users/register (닉네임 중복) → 409 Conflict")
	void register_conflict_nickname_409() throws Exception {
		willThrow(new ConflictException(
				"이미 사용중인 닉네임입니다.", "DUPLICATE_NICKNAME", "nickname"))
				.given(userService).register(any());
		
		mvc.perform(post(BASE_URL + "/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(validRegisterJson().replace("KIM", "DUP")))
				.andExpect(status().isConflict());
	}
	
	@Test
	@DisplayName("GET /api/users/availability?type=NICKNAME&value=KIM → 200 {isAvailable:true}")
	void availability_ok() throws Exception {
		given(userService.isNicknameAvailable("KIM")).willReturn(true);
		
		mvc.perform(get(BASE_URL + "/availability")
						.param("type", AvailabilityType.NICKNAME.name())
						.param("value", "KIM")
						.accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.isAvailable").value(true));
	}
	
	@Test
	@DisplayName("GET /api/users/availability (잘못된 type) → 400 Bad Request")
	void availability_invalidEnum_400() throws Exception {
		mvc.perform(get(BASE_URL + "/availability")
						.param("type", "WRONG")
						.param("value", "KIM"))
				.andExpect(status().isBadRequest());
	}
	
	@Test
	@DisplayName("GET /api/users/availability (value 누락) → 400 Bad Request")
	void availability_missingParam_400() throws Exception {
		mvc.perform(get(BASE_URL + "/availability")
						.param("type", "NICKNAME"))
				.andExpect(status().isBadRequest());
	}
	
	@Test
	@DisplayName("GET /api/users/account (미인증) → 401 ProblemDetail")
	void account_unauthorized() throws Exception {
		mvc.perform(get(BASE_URL + "/account").accept(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.instance").value("/api/users/account"));
	}
	
	@Test
	@DisplayName("GET /api/users/account (인증) → 200 Profile + no-store")
	void account_ok() throws Exception {
		given(securityUtil.requirePrincipalEmail(any())).willReturn("me@ex.com");
		Profile profile = Profile.builder()
				.userId(10L)
				.email("me@ex.com")
				.nickname("ME")
				.build();
		given(userService.getUserByEmail("me@ex.com")).willReturn(Optional.of(profile));
		
		mvc.perform(get(BASE_URL + "/account")
						.with(user("me@ex.com"))
						.accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.email").value("me@ex.com"))
				.andExpect(jsonPath("$.nickname").value("ME"));
	}
	
	@Test
	@DisplayName("GET /api/users/account (사용자 없음) → 404 ProblemDetail")
	void account_notFound_404() throws Exception {
		given(securityUtil.requirePrincipalEmail(any())).willReturn("me@ex.com");
		given(userService.getUserByEmail("me@ex.com")).willReturn(Optional.empty());
		
		mvc.perform(get(BASE_URL + "/account")
						.with(user("me@ex.com"))
						.accept(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
	}
	
	@Test
	@DisplayName("PATCH /api/users/account (인증) → 204 No Content")
	void update_account_noContent() throws Exception {
		given(securityUtil.requirePrincipalEmail(any())).willReturn("me@ex.com");
		
		mvc.perform(patch(BASE_URL + "/account")
						.with(user("me@ex.com"))
						.contentType(MediaType.APPLICATION_JSON)
						.content(validUpdateJson()))
				.andExpect(status().isNoContent());
		
		then(userService).should().updateUser(eq("me@ex.com"), any());
	}
	
	@Test
	@DisplayName("PATCH /api/users/account (미인증) → 401")
	void update_account_unauth_401() throws Exception {
		mvc.perform(patch(BASE_URL + "/account")
						.contentType(MediaType.APPLICATION_JSON)
						.content(validUpdateJson()))
				.andExpect(status().isUnauthorized());
	}
	
	@Test
	@DisplayName("PATCH /api/users/account (검증 실패) → 422")
	void update_account_422() throws Exception {
		given(securityUtil.requirePrincipalEmail(any())).willReturn("me@ex.com");
		
		mvc.perform(patch(BASE_URL + "/account")
						.with(user("me@ex.com"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
                    {"nickname":""}
                    """))
				.andExpect(status().isUnprocessableEntity())
				.andExpect(header().string("Content-Type", startsWith("application/problem+json")))
				.andExpect(jsonPath("$.status").value(422));
	}
	
	@Test
	@DisplayName("DELETE /api/users/account (인증) → 204 + 쿠키 삭제 호출")
	void delete_account_noContent() throws Exception {
		given(securityUtil.requirePrincipalEmail(any())).willReturn("me@ex.com");
		
		mvc.perform(delete(BASE_URL + "/account")
						.with(user("me@ex.com")))
				.andExpect(status().isNoContent());
		
		then(userService).should().deleteUser("me@ex.com");
		then(jwtUtil).should().clearJwtCookie(any());
	}
	
	@Test
	@DisplayName("DELETE /api/users/account (미인증) → 401")
	void delete_account_unauth_401() throws Exception {
		mvc.perform(delete(BASE_URL + "/account"))
				.andExpect(status().isUnauthorized());
	}
	
	@Test
	@DisplayName("PATCH /api/users/account/password (인증, 유효) → 204 + no-store + 쿠키 삭제")
	void change_password_noContent() throws Exception {
		given(securityUtil.requirePrincipalEmail(any())).willReturn("me@ex.com");
		
		mvc.perform(patch(BASE_URL + "/account/password")
						.with(user("me@ex.com"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
                    {"currentPassword":"OldPw!1aB","password":"NewPw12!Abc","confirmPassword":"NewPw12!Abc"}
                    """))
				.andExpect(status().isNoContent())
				.andExpect(header().string("Cache-Control", "no-store"));
		
		then(userService).should().changePasswordWithCurrentCheck(
				eq("me@ex.com"), anyString(), anyString(), anyString());
		then(jwtUtil).should().clearJwtCookie(any());
	}
	
	@Test
	@DisplayName("PATCH /api/users/account/password (유효성 실패) → 422 ProblemDetail")
	void change_password_422() throws Exception {
		mvc.perform(patch(BASE_URL + "/account/password")
						.with(user("me@ex.com"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
                    {"currentPassword":"x","password":"y","confirmPassword":"z"}
                    """))
				.andExpect(status().isUnprocessableEntity())
				.andExpect(header().string("Content-Type", startsWith("application/problem+json")))
				.andExpect(jsonPath("$.status").value(422));
	}
	
	@Test
	@DisplayName("PATCH /api/users/account/password (미인증) → 401")
	void change_password_unauth_401() throws Exception {
		mvc.perform(patch(BASE_URL + "/account/password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
                    {"currentPassword":"x","password":"y","confirmPassword":"y"}
                    """))
				.andExpect(status().isUnauthorized());
	}
	
	@Test
	@DisplayName("PATCH /api/users/account/password (Malformed JSON) → 400")
	void change_password_malformed_400() throws Exception {
		mvc.perform(patch(BASE_URL + "/account/password")
						.with(user("me@ex.com"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"currentPassword\":\"x\",\"password\":\"y\""))
				.andExpect(status().isBadRequest());
	}
	
	private String validRegisterJson() {
		return """
            {
              "email":"kim@ex.com",
              "password":"Qwer1234!",
              "confirmPassword":"Qwer1234!",
              "nickname":"KIM",
              "phoneNumber":"010-1234-5678",
              "gender":"male",
              "age":28,
              "termsAccepted": true
            }
            """;
	}
	
	private String invalidRegisterJson() {
		return """
            {
              "email":"invalid",
              "password":"short",
              "confirmPassword":"mismatch",
              "nickname":"",
              "phoneNumber":"01012345678",
              "gender":"male",
              "age":28,
              "termsAccepted": true
            }
            """;
	}
	
	private String validUpdateJson() {
		return """
            {
              "nickname":"NEWME",
              "fullName":"김테스트",
              "age":28,
              "gender":"male",
              "phoneNumber":"010-1111-2222",
              "mentalState":"우울증",
              "chatGoal":"상담받기"
            }
            """;
	}
}
