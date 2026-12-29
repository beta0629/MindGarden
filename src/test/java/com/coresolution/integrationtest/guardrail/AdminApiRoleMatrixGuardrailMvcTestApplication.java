package com.coresolution.integrationtest.guardrail;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Optional;
import com.coresolution.consultation.config.MethodSecurityPermissionConfig;
import com.coresolution.consultation.controller.AdminController;
import com.coresolution.consultation.controller.AdminMonthlySubscriptionController;
import com.coresolution.consultation.controller.ConsultationRecordAccessLogAdminController;
import com.coresolution.consultation.controller.SalaryManagementController;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.repository.BranchRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ConsultationRecordAccessLogRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.security.CatalogPermissionEvaluator;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.MappingTerminationService;
import com.coresolution.consultation.service.MonthlySubscriptionPreviewService;
import com.coresolution.consultation.service.MonthlySubscriptionRefundPreviewService;
import com.coresolution.consultation.service.SalaryManagementService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.consultation.service.support.ResourceOwnerAccessGuard;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.web.config.SpringDataWebConfiguration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 가드레일1 MockMvc — CatalogPermissionEvaluator + method security 부트스트랩.
 *
 * <p>패키지를 {@code com.coresolution.integrationtest.*} 에 두어 메인 앱 ComponentScan 밖에 둔다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@Configuration
@EnableAutoConfiguration(exclude = {
        DataSourceAutoConfiguration.class,
        HibernateJpaAutoConfiguration.class,
        FlywayAutoConfiguration.class,
        RedisAutoConfiguration.class,
        RedisRepositoriesAutoConfiguration.class
})
@EnableMethodSecurity(prePostEnabled = true)
@Import({
        MethodSecurityPermissionConfig.class,
        CatalogPermissionEvaluator.class,
        GlobalExceptionHandler.class,
        SpringDataWebConfiguration.class,
        AdminApiRoleMatrixGuardrailMvcTestApplication.UnauthenticatedAs401Advice.class
})
public class AdminApiRoleMatrixGuardrailMvcTestApplication {

    public static final String TENANT_A = "tenant-guardrail-a";
    public static final long MAPPING_A = 8001L;

    @Bean
    DynamicPermissionService dynamicPermissionService() {
        return Mockito.mock(DynamicPermissionService.class);
    }

    @Bean
    AdminService adminService() {
        return Mockito.mock(AdminService.class);
    }

    @Bean
    MappingTerminationService mappingTerminationService() {
        return Mockito.mock(MappingTerminationService.class);
    }

    @Bean
    ConsultationRecordAccessLogRepository consultationRecordAccessLogRepository() {
        return Mockito.mock(ConsultationRecordAccessLogRepository.class);
    }

    @Bean
    SalaryManagementService salaryManagementService() {
        return Mockito.mock(SalaryManagementService.class);
    }

    @Bean
    ConsultantClientMappingRepository consultantClientMappingRepository() {
        ConsultantClientMappingRepository repo = Mockito.mock(ConsultantClientMappingRepository.class);
        ConsultantClientMapping mappingA = new ConsultantClientMapping();
        mappingA.setId(MAPPING_A);
        Mockito.when(repo.findByTenantIdAndId(TENANT_A, MAPPING_A)).thenReturn(Optional.of(mappingA));
        return repo;
    }

    @Bean
    UserRepository userRepository() {
        return Mockito.mock(UserRepository.class);
    }

    @Bean
    @SuppressWarnings("unchecked")
    ObjectProvider<BranchRepository> branchRepositoryProvider() {
        ObjectProvider<BranchRepository> provider = Mockito.mock(ObjectProvider.class);
        Mockito.when(provider.getIfAvailable()).thenReturn(Mockito.mock(BranchRepository.class));
        return provider;
    }

    @Bean
    ClientPathAccessGuard clientPathAccessGuard(
            ConsultantClientMappingRepository mappingRepository,
            UserRepository userRepository) {
        return new ClientPathAccessGuard(mappingRepository, userRepository);
    }

    @Bean
    ResourceOwnerAccessGuard resourceOwnerAccessGuard(
            ClientPathAccessGuard clientPathAccessGuard,
            ObjectProvider<BranchRepository> branchRepositoryProvider,
            ConsultantClientMappingRepository mappingRepository) throws Exception {
        return build(ResourceOwnerAccessGuard.class,
                clientPathAccessGuard, branchRepositoryProvider, mappingRepository);
    }

    @Bean
    AdminController adminController(
            ClientPathAccessGuard clientPathAccessGuard,
            ResourceOwnerAccessGuard resourceOwnerAccessGuard,
            AdminService adminService,
            MappingTerminationService mappingTerminationService) throws Exception {
        return build(AdminController.class,
                clientPathAccessGuard, resourceOwnerAccessGuard, adminService, mappingTerminationService);
    }

    @Bean
    ConsultationRecordAccessLogAdminController consultationRecordAccessLogAdminController(
            ClientPathAccessGuard clientPathAccessGuard,
            ConsultationRecordAccessLogRepository accessLogRepository) throws Exception {
        return build(ConsultationRecordAccessLogAdminController.class,
                clientPathAccessGuard, accessLogRepository);
    }

    @Bean
    SalaryManagementController salaryManagementController(
            SalaryManagementService salaryManagementService,
            ResourceOwnerAccessGuard resourceOwnerAccessGuard) throws Exception {
        return build(SalaryManagementController.class,
                salaryManagementService, resourceOwnerAccessGuard);
    }

    @Bean
    MonthlySubscriptionPreviewService monthlySubscriptionPreviewService() {
        return Mockito.mock(MonthlySubscriptionPreviewService.class);
    }

    @Bean
    MonthlySubscriptionRefundPreviewService monthlySubscriptionRefundPreviewService() {
        return Mockito.mock(MonthlySubscriptionRefundPreviewService.class);
    }

    @Bean
    AdminMonthlySubscriptionController adminMonthlySubscriptionController(
            MonthlySubscriptionPreviewService monthlySubscriptionPreviewService,
            MonthlySubscriptionRefundPreviewService monthlySubscriptionRefundPreviewService,
            ResourceOwnerAccessGuard resourceOwnerAccessGuard) {
        return new AdminMonthlySubscriptionController(monthlySubscriptionPreviewService,
                monthlySubscriptionRefundPreviewService, resourceOwnerAccessGuard);
    }

    private static <T> T build(Class<T> type, Object... provided) throws Exception {
        Constructor<?> ctor = Arrays.stream(type.getDeclaredConstructors())
                .max(Comparator.comparingInt(Constructor::getParameterCount))
                .orElseThrow();
        Object[] args = Arrays.stream(ctor.getParameterTypes())
                .map(p -> Arrays.stream(provided).filter(p::isInstance).findFirst()
                        .orElseGet(() -> Mockito.mock(p)))
                .toArray();
        ctor.setAccessible(true);
        return type.cast(ctor.newInstance(args));
    }

    /**
     * 필터 체인 없이 메서드 시큐리티만 쓸 때 미인증을 401 로 맞춘다.
     * authenticated AccessDenied 는 403.
     */
    @Order(Ordered.HIGHEST_PRECEDENCE)
    @RestControllerAdvice
    static class UnauthenticatedAs401Advice {
        @ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
        ResponseEntity<Void> unauthenticated(AuthenticationCredentialsNotFoundException ex) {
            return ResponseEntity.status(401).build();
        }

        @ExceptionHandler(AccessDeniedException.class)
        ResponseEntity<Void> accessDenied(AccessDeniedException ex) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null || !auth.isAuthenticated()
                    || "anonymousUser".equals(auth.getPrincipal())) {
                return ResponseEntity.status(401).build();
            }
            return ResponseEntity.status(403).build();
        }
    }
}
