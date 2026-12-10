package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.core.context.TenantContextHolder;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.data.domain.PageRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.format.datetime.standard.DateTimeFormatterRegistrar;
import org.springframework.format.support.FormattingConversionService;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * UserController HTTP 상태코드 역할 매트릭스 (standalone MockMvc + GEH).
 *
 * <p>프로덕션 정책을 바꾸지 않고 실측 상태코드를 고정한다. 보안 의도와 다른 실측은
 * DisplayName·완료 보고 구멍 목록으로만 기록한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@DisplayName("UserController — HTTP 상태 매트릭스")
class UserControllerHttpStatusMatrixMvcTest {

    private static final String TENANT_A = "tenant-user-http-a";
    private static final String TENANT_B = "tenant-user-http-b";
    private static final long TARGET_ID = 99L;
    private static final long CLIENT_ID = 20L;
    private static final long MISSING_ID = 999999999L;
    private static final String BASE = "/api/v1/users";
    private static final String PROFILE_IMAGE = BASE + "/" + CLIENT_ID + "/profile-image";

    private UserService userService;
    private DynamicPermissionService dynamicPermissionService;
    private ConsultantClientMappingRepository mappingRepository;
    private UserRepository userRepository;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
        userService = mock(UserService.class);
        dynamicPermissionService = mock(DynamicPermissionService.class);
        mappingRepository = mock(ConsultantClientMappingRepository.class);
        userRepository = mock(UserRepository.class);
        ClientPathAccessGuard clientGuard = new ClientPathAccessGuard(mappingRepository, userRepository);
        stubUserServiceHappyPaths();

        FormattingConversionService conversionService = new FormattingConversionService();
        DateTimeFormatterRegistrar registrar = new DateTimeFormatterRegistrar();
        registrar.setUseIsoFormat(true);
        registrar.registerFormatters(conversionService);

        mockMvc = MockMvcBuilders.standaloneSetup(
                        new UserController(userService, dynamicPermissionService, clientGuard))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setConversionService(conversionService)
                .build();
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    // ------------------------------------------------------------------ writes
    @Test
    @DisplayName("role/grade/active — 미인증 → 401, 서비스 미호출")
    void writes_unauthenticated_unauthorized() throws Exception {
        for (MockHttpServletRequestBuilder req : writeRequests()) {
            mockMvc.perform(withCaller(req, null, null)).andExpect(status().isUnauthorized());
        }
        verify(userService, never()).changeUserRole(anyLong(), anyString());
        verify(userService, never()).changeUserGrade(anyLong(), anyString());
        verify(userService, never()).setUserActive(anyLong(), anyBoolean());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("deniedWriteCallers")
    @DisplayName("role/grade/active — 비관리자 → 403, 서비스 미호출")
    void writes_deniedRoles_forbidden(String label, User caller, boolean stubUserManage) throws Exception {
        if (stubUserManage) {
            when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE"))).thenReturn(true);
        } else {
            lenient().when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE")))
                    .thenReturn(false);
        }
        for (MockHttpServletRequestBuilder req : writeRequests()) {
            mockMvc.perform(withCaller(req, caller, null)).andExpect(status().isForbidden());
        }
        verify(userService, never()).changeUserRole(anyLong(), anyString());
        verify(userService, never()).changeUserGrade(anyLong(), anyString());
        verify(userService, never()).setUserActive(anyLong(), anyBoolean());
    }

    static Stream<org.junit.jupiter.params.provider.Arguments> deniedWriteCallers() {
        return Stream.of(
                org.junit.jupiter.params.provider.Arguments.of("CONSULTANT",
                        user(10L, UserRole.CONSULTANT, TENANT_A), false),
                org.junit.jupiter.params.provider.Arguments.of("CLIENT",
                        user(12L, UserRole.CLIENT, TENANT_A), false),
                org.junit.jupiter.params.provider.Arguments.of("STAFF USER_MANAGE=false",
                        user(11L, UserRole.STAFF, TENANT_A), false),
                org.junit.jupiter.params.provider.Arguments.of("STAFF USER_MANAGE=true (ADMIN 전용)",
                        user(11L, UserRole.STAFF, TENANT_A), true));
    }

    @Test
    @DisplayName("같은 테넌트 ADMIN+USER_MANAGE — role/grade/active 200 + 서비스 호출")
    void writes_sameTenantAdmin_ok() throws Exception {
        User admin = user(1L, UserRole.ADMIN, TENANT_A);
        when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE"))).thenReturn(true);

        mockMvc.perform(withCaller(put(BASE + "/" + TARGET_ID + "/role").param("newRole", "STAFF"), admin, null))
                .andExpect(status().isOk());
        mockMvc.perform(withCaller(put(BASE + "/" + TARGET_ID + "/grade").param("newGrade", "GOLD"), admin, null))
                .andExpect(status().isOk());
        mockMvc.perform(withCaller(put(BASE + "/" + TARGET_ID + "/active").param("isActive", "true"), admin, null))
                .andExpect(status().isOk());

        verify(userService).changeUserRole(TARGET_ID, "STAFF");
        verify(userService).changeUserGrade(TARGET_ID, "GOLD");
        verify(userService).setUserActive(TARGET_ID, true);
    }

    @Test
    @DisplayName("ADMIN+없는 id role/grade — EntityNotFound → GEH 404")
    void writes_missingId_notFound() throws Exception {
        User admin = user(1L, UserRole.ADMIN, TENANT_A);
        when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE"))).thenReturn(true);
        doThrow(new EntityNotFoundException("활성 사용자를 찾을 수 없습니다: " + MISSING_ID))
                .when(userService).changeUserRole(eq(MISSING_ID), anyString());
        doThrow(new EntityNotFoundException("활성 사용자를 찾을 수 없습니다: " + MISSING_ID))
                .when(userService).changeUserGrade(eq(MISSING_ID), anyString());

        mockMvc.perform(withCaller(put(BASE + "/" + MISSING_ID + "/role").param("newRole", "STAFF"), admin, null))
                .andExpect(status().isNotFound());
        mockMvc.perform(withCaller(
                        put(BASE + "/" + MISSING_ID + "/grade").param("newGrade", "CONSULTANT_JUNIOR"), admin, null))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("다른 테넌트 ADMIN+USER_MANAGE — role/grade/active TenantContext 불일치 → 403 + 서비스 never")
    void writes_otherTenantAdmin_forbidden() throws Exception {
        User adminB = user(900L, UserRole.ADMIN, TENANT_B);
        when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE"))).thenReturn(true);

        mockMvc.perform(withCaller(put(BASE + "/" + TARGET_ID + "/role").param("newRole", "STAFF"), adminB, TENANT_A))
                .andExpect(status().isForbidden());
        mockMvc.perform(withCaller(put(BASE + "/" + TARGET_ID + "/grade").param("newGrade", "GOLD"), adminB, TENANT_A))
                .andExpect(status().isForbidden());
        mockMvc.perform(withCaller(put(BASE + "/" + TARGET_ID + "/active").param("isActive", "true"), adminB, TENANT_A))
                .andExpect(status().isForbidden());

        verify(userService, never()).changeUserRole(anyLong(), anyString());
        verify(userService, never()).changeUserGrade(anyLong(), anyString());
        verify(userService, never()).setUserActive(anyLong(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    // --------------------------------------------------------------- list GETs
    @Test
    @DisplayName("목록·통계 GET — 미인증 → 401")
    void listGets_unauthenticated_unauthorized() throws Exception {
        for (String uri : listGetUris()) {
            mockMvc.perform(withCaller(get(uri), null, null)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    @DisplayName("목록·통계 GET — CONSULTANT·CLIENT → 403")
    void listGets_deniedRoles_forbidden() throws Exception {
        lenient().when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE")))
                .thenReturn(false);
        for (User caller : List.of(
                user(10L, UserRole.CONSULTANT, TENANT_A),
                user(12L, UserRole.CLIENT, TENANT_A))) {
            for (String uri : listGetUris()) {
                mockMvc.perform(withCaller(get(uri), caller, null)).andExpect(status().isForbidden());
            }
        }
    }

    @Test
    @DisplayName("목록·통계 GET — STAFF USER_MANAGE 미부여 → 403")
    void listGets_staff_withoutUserManage_forbidden() throws Exception {
        User staff = user(11L, UserRole.STAFF, TENANT_A);
        when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE")))
                .thenReturn(false);
        for (String uri : listGetUris()) {
            mockMvc.perform(withCaller(get(uri), staff, null)).andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("목록·통계 GET — STAFF USER_MANAGE 부여 mock → 200")
    void listGets_staff_withUserManage_ok() throws Exception {
        User staff = user(11L, UserRole.STAFF, TENANT_A);
        when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE")))
                .thenReturn(true);
        for (String uri : listGetUris()) {
            mockMvc.perform(withCaller(get(uri), staff, null)).andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("목록·통계 GET — 같은 테넌트 ADMIN → 200 (전체 루프)")
    void listGets_sameTenantAdmin_ok() throws Exception {
        User admin = user(1L, UserRole.ADMIN, TENANT_A);
        for (String uri : listGetUris()) {
            mockMvc.perform(withCaller(get(uri), admin, null)).andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("목록·통계 GET 표본 — 다른 테넌트 ADMIN TenantContext 불일치 → 403")
    void listGets_otherTenantAdmin_forbidden() throws Exception {
        User adminB = user(900L, UserRole.ADMIN, TENANT_B);
        lenient().when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE")))
                .thenReturn(true);
        for (String uri : List.of(
                BASE + "/role/CLIENT",
                BASE + "/statistics/by-role",
                BASE + "/email/a%40example.com")) {
            mockMvc.perform(withCaller(get(uri), adminB, TENANT_A)).andExpect(status().isForbidden());
        }
    }

    // ---------------------------------------------------------- deleted routes
    @Test
    @DisplayName("삭제된 User 쓰기·중복검사 — NoHandlerFound → GEH 404")
    void deletedUserWriteAndDuplicateRoutes_unmapped() throws Exception {
        User admin = user(1L, UserRole.ADMIN, TENANT_A);
        when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE"))).thenReturn(true);

        List<MockHttpServletRequestBuilder> deleted = List.of(
                delete(BASE + "/" + TARGET_ID + "/account"),
                post(BASE + "/" + TARGET_ID + "/restore-account"),
                put(BASE + "/" + TARGET_ID + "/verify-email"),
                put(BASE + "/" + TARGET_ID + "/experience"),
                put(BASE + "/" + TARGET_ID + "/consultations/increment"),
                put(BASE + "/" + TARGET_ID + "/last-login"),
                put(BASE + "/" + TARGET_ID + "/password").param("oldPassword", "x").param("newPassword", "y"),
                post(BASE + "/reset-password").param("email", "a@example.com"),
                get(BASE + "/duplicate-check/email").param("email", "a@example.com"),
                get(BASE + "/duplicate-check/nickname").param("nickname", "n"),
                get(BASE + "/duplicate-check/phone").param("phone", "01012345678"));

        for (MockHttpServletRequestBuilder req : deleted) {
            MvcResult result = mockMvc.perform(withCaller(req, admin, null)).andReturn();
            assertThat(result.getResponse().getStatus())
                    .as("삭제 URL은 404(또는 405), 500 금지")
                    .isIn(404, 405);
            if (result.getResponse().getStatus() == 404) {
                assertThat(result.getResolvedException())
                        .isInstanceOfAny(
                                NoResourceFoundException.class,
                                org.springframework.web.servlet.NoHandlerFoundException.class);
            }
        }
        verify(userService, never()).changeUserRole(anyLong(), anyString());
        verify(userService, never()).changePassword(anyLong(), anyString(), anyString());
        verify(userService, never()).isDuplicateExcludingId(any(), anyString(), anyString());
    }

    // ---------------------------------------------------------- profile-image (삭제)
    @Test
    @DisplayName("삭제된 GET /{userId}/profile-image — NoHandlerFound → 404/405")
    void profileImage_deletedRoute_notFound() throws Exception {
        User admin = user(1L, UserRole.ADMIN, TENANT_A);
        MvcResult result = mockMvc.perform(withCaller(get(PROFILE_IMAGE), admin, null)).andReturn();
        assertThat(result.getResponse().getStatus())
                .as("삭제된 profile-image URL은 404(또는 405), 500 금지")
                .isIn(404, 405);
        if (result.getResponse().getStatus() == 404) {
            assertThat(result.getResolvedException())
                    .isInstanceOfAny(
                            NoResourceFoundException.class,
                            org.springframework.web.servlet.NoHandlerFoundException.class);
        }
    }

    private void stubUserServiceHappyPaths() {
        PageRequest page = PageRequest.of(0, 10);
        lenient().when(userService.findByRole(anyString())).thenReturn(Collections.emptyList());
        lenient().when(userService.findByRole(anyString(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList(), page, 0));
        lenient().when(userService.countByRole(anyString())).thenReturn(0L);
        lenient().when(userService.findByGrade(anyString())).thenReturn(Collections.emptyList());
        lenient().when(userService.findByGrade(anyString(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList(), page, 0));
        lenient().when(userService.countByGrade(anyString())).thenReturn(0L);
        lenient().when(userService.findByIsActive(anyBoolean())).thenReturn(Collections.emptyList());
        lenient().when(userService.findByIsActive(anyBoolean(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList(), page, 0));
        lenient().when(userService.countByIsActive(anyBoolean())).thenReturn(0L);
        lenient().when(userService.findByGender(anyString())).thenReturn(Collections.emptyList());
        lenient().when(userService.countByGender(anyString())).thenReturn(0L);
        lenient().when(userService.findByAgeGroup(anyString())).thenReturn(Collections.emptyList());
        lenient().when(userService.countByAgeGroup(anyString())).thenReturn(0L);
        lenient().when(userService.findByCreatedAtBetween(any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(Collections.emptyList());
        lenient().when(userService.findByCreatedAtBetween(
                        any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList(), page, 0));
        lenient().when(userService.findByLastLoginAtBetween(any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(Collections.emptyList());
        lenient().when(userService.findByNameContaining(anyString())).thenReturn(Collections.emptyList());
        lenient().when(userService.findByNameContaining(anyString(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList(), page, 0));
        lenient().when(userService.findByNicknameContaining(anyString())).thenReturn(Collections.emptyList());
        lenient().when(userService.findByNicknameContaining(anyString(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList(), page, 0));
        lenient().when(userService.findByEmailContaining(anyString())).thenReturn(Collections.emptyList());
        lenient().when(userService.findByEmailContaining(anyString(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList(), page, 0));
        lenient().when(userService.findByPhoneContaining(anyString())).thenReturn(Collections.emptyList());
        lenient().when(userService.findByPhoneContaining(anyString(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList(), page, 0));
        lenient().when(userService.findByComplexCriteria(
                        any(), any(), any(), any(), any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList(), page, 0));
        lenient().when(userService.getUserStatisticsByBranchCode(any())).thenReturn(new Object[] {0});
        lenient().when(userService.getUserStatisticsByRole()).thenReturn(Collections.emptyList());
        lenient().when(userService.getUserStatisticsByGrade()).thenReturn(Collections.emptyList());
        lenient().when(userService.getUserStatisticsByGender()).thenReturn(Collections.emptyList());
        lenient().when(userService.getUserStatisticsByAgeGroup()).thenReturn(Collections.emptyList());
        lenient().when(userService.findRecentLoginUsers(anyInt())).thenReturn(Collections.emptyList());
        lenient().when(userService.findInactiveUsers(any(LocalDateTime.class))).thenReturn(Collections.emptyList());
        lenient().when(userService.findByExperiencePointsGreaterThanEqual(anyLong()))
                .thenReturn(Collections.emptyList());
        lenient().when(userService.findByExperiencePointsGreaterThanEqual(anyLong(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList(), page, 0));
        lenient().when(userService.findByTotalConsultationsGreaterThanEqual(anyInt()))
                .thenReturn(Collections.emptyList());
        lenient().when(userService.findByTotalConsultationsGreaterThanEqual(anyInt(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(Collections.emptyList(), page, 0));

        User sample = user(TARGET_ID, UserRole.CLIENT, TENANT_A);
        sample.setEmail("a@example.com");
        sample.setNickname("nick");
        sample.setPhone("01012345678");
        lenient().when(userService.findByEmail(anyString())).thenReturn(Optional.of(sample));
        lenient().when(userService.findByNickname(anyString())).thenReturn(Optional.of(sample));
        lenient().when(userService.findByPhone(anyString())).thenReturn(Optional.of(sample));
    }

    private static List<MockHttpServletRequestBuilder> writeRequests() {
        return List.of(
                put(BASE + "/" + TARGET_ID + "/role").param("newRole", "STAFF"),
                put(BASE + "/" + TARGET_ID + "/grade").param("newGrade", "GOLD"),
                put(BASE + "/" + TARGET_ID + "/active").param("isActive", "false"));
    }

    private static List<String> listGetUris() {
        String page = "?page=0&size=10";
        String between = "?startDate=2020-01-01T00:00:00&endDate=2030-01-01T00:00:00";
        return List.of(
                BASE + "/email/a%40example.com",
                BASE + "/nickname/nick",
                BASE + "/phone/01012345678",
                BASE + "/role/CLIENT",
                BASE + "/role/CLIENT/page" + page,
                BASE + "/role/CLIENT/count",
                BASE + "/grade/GOLD",
                BASE + "/grade/GOLD/page" + page,
                BASE + "/grade/GOLD/count",
                BASE + "/status/true",
                BASE + "/status/true/page" + page,
                BASE + "/status/true/count",
                BASE + "/gender/M",
                BASE + "/gender/M/count",
                BASE + "/age-group/30s",
                BASE + "/age-group/30s/count",
                BASE + "/created-between" + between,
                BASE + "/created-between/page" + between + "&page=0&size=10",
                BASE + "/last-login-between" + between,
                BASE + "/search/name?name=a",
                BASE + "/search/name/page?name=a&page=0&size=10",
                BASE + "/search/nickname?nickname=n",
                BASE + "/search/nickname/page?nickname=n&page=0&size=10",
                BASE + "/search/email?email=a",
                BASE + "/search/email/page?email=a&page=0&size=10",
                BASE + "/search/phone?phone=010",
                BASE + "/search/phone/page?phone=010&page=0&size=10",
                BASE + "/search/complex" + page,
                BASE + "/statistics/overall",
                BASE + "/statistics/by-role",
                BASE + "/statistics/by-grade",
                BASE + "/statistics/by-gender",
                BASE + "/statistics/by-age-group",
                BASE + "/recent-login?limit=10",
                BASE + "/inactive?cutoffDate=2020-01-01T00:00:00",
                BASE + "/experience/1",
                BASE + "/experience/1/page" + page,
                BASE + "/consultations/1",
                BASE + "/consultations/1/page" + page);
    }

    private static MockHttpServletRequestBuilder withCaller(
            MockHttpServletRequestBuilder builder, User caller, String contextTenantId) {
        if (caller != null) {
            MockHttpSession session = new MockHttpSession();
            session.setAttribute(SessionConstants.USER_OBJECT, caller);
            session.setAttribute(SessionConstants.TENANT_ID, caller.getTenantId());
            String tenant = contextTenantId != null ? contextTenantId : caller.getTenantId();
            builder.session(session).with(request -> {
                TenantContextHolder.setTenantId(tenant);
                return request;
            });
        }
        return builder;
    }

    private static User user(long id, UserRole role, String tenantId) {
        User u = new User();
        u.setId(id);
        u.setUserId("u-" + id);
        u.setEmail("u" + id + "@example.com");
        u.setRole(role);
        u.setTenantId(tenantId);
        return u;
    }
}
