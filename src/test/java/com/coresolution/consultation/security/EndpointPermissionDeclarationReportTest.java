package com.coresolution.consultation.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.coresolution.consultation.annotation.RequireRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.GenericBeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.annotation.Secured;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import jakarta.annotation.security.RolesAllowed;

/**
 * Phase-1 엔드포인트 권한 선언 인벤토리 스캐너 (REPORT 모드 기본).
 *
 * <p>{@link RequestMappingHandlerMapping} 으로 컨트롤러 핸들러를 수집하고
 * {@link EndpointPermissionDeclaration} 으로 분류한다. DB·풀 Spring Boot 컨텍스트 없이
 * {@link GenericApplicationContext} + lazy 컨트롤러 빈으로 수 초 내 완료한다
 * ({@code AdminApiGuardCoverageTest} 와 동일 패턴).</p>
 *
 * <p><b>기본</b>: REPORT — stdout + {@code target/security/endpoint-permission-declaration-report.txt}
 * 에 요약·목록을 쓰고 빌드는 통과한다.</p>
 *
 * <p><b>Enforce</b>: {@code -Dmindgarden.security.endpoint-permission.enforce=true}
 * (또는 env {@code MINDGARDEN_SECURITY_ENDPOINT_PERMISSION_ENFORCE=true}) 이면
 * {@code NONE}/{@code HARDCODED_ROLE} 잔여 시 실패한다.</p>
 *
 * <p>인벤토리 SSOT: 본 테스트 출력. 이후 마이그레이션 단계는 이 리포트 기준으로
 * PUBLIC 표기 → money → STAFF/counselor → legacy role-name lookup 제거 순으로 진행한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("Phase-1 엔드포인트 권한 선언 인벤토리 스캐너")
class EndpointPermissionDeclarationReportTest {

    private static final String BASE_PACKAGE = "com.coresolution";
    private static final Path REPORT_OUT =
            Path.of("target/security/endpoint-permission-declaration-report.txt");

    /** 권한 코드 기반 (PermissionEvaluator / hasPermission). */
    private static final Pattern PERMISSION_EXPRESSION =
            Pattern.compile("hasPermission\\s*\\(");

    /** 역할·권한 문자열 하드코딩 (permission code 아님). */
    private static final Pattern ROLE_EXPRESSION = Pattern.compile(
            "has(Any)?(Role|Authority)\\s*\\(|isAuthenticated\\s*\\(|denyAll|permitAll");

    @Test
    @DisplayName("전 핸들러 분류 리포트 (기본 REPORT · enforce 시 NONE/HARDCODED_ROLE fail)")
    void reportAllEndpointPermissionDeclarations() throws Exception {
        Map<String, HandlerMethod> handlers = collectAllHandlers();
        assertFalse(handlers.isEmpty(), "컨트롤러 핸들러를 하나도 찾지 못했습니다 — 스캔 패키지를 확인하세요");

        Map<EndpointPermissionDeclaration, List<String>> byClass =
                new EnumMap<>(EndpointPermissionDeclaration.class);
        for (EndpointPermissionDeclaration d : EndpointPermissionDeclaration.values()) {
            byClass.put(d, new ArrayList<>());
        }

        Map<String, EndpointPermissionDeclaration> classified = new TreeMap<>();
        for (Map.Entry<String, HandlerMethod> e : handlers.entrySet()) {
            EndpointPermissionDeclaration decl = classify(e.getValue());
            String line = e.getKey() + " :: " + handlerKey(e.getValue().getMethod())
                    + " => " + decl.name();
            classified.put(e.getKey() + " " + handlerKey(e.getValue().getMethod()), decl);
            byClass.get(decl).add(line);
        }

        String report = buildReport(handlers.size(), byClass);
        System.out.println(report);
        Files.createDirectories(REPORT_OUT.getParent());
        Files.writeString(REPORT_OUT, report, StandardCharsets.UTF_8);

        if (EndpointPermissionEnforceFlag.isEnforceEnabled()) {
            List<String> violations = new ArrayList<>();
            violations.addAll(byClass.get(EndpointPermissionDeclaration.NONE));
            violations.addAll(byClass.get(EndpointPermissionDeclaration.HARDCODED_ROLE));
            assertTrue(violations.isEmpty(),
                    "enforce 모드: NONE/HARDCODED_ROLE 잔여 " + violations.size() + "건\n"
                            + violations.stream().limit(50).collect(Collectors.joining("\n"))
                            + (violations.size() > 50 ? "\n... (" + violations.size() + " total)" : "")
                            + "\n전체: " + REPORT_OUT);
        }

        // REPORT 모드에서도 스캔이 동작했음을 고정 (CI green)
        assertTrue(classified.size() == handlers.size());
    }

    /**
     * 핸들러 분류. 우선순위: PUBLIC → DECLARED(hasPermission) → HARDCODED_ROLE → NONE.
     *
     * @param handler 핸들러
     * @return 분류
     */
    static EndpointPermissionDeclaration classify(HandlerMethod handler) {
        Method method = handler.getMethod();
        Class<?> beanType = handler.getBeanType();

        if (hasAnnotation(method, PublicEndpoint.class)
                || hasAnnotation(beanType, PublicEndpoint.class)) {
            return EndpointPermissionDeclaration.PUBLIC;
        }

        String preAuthorize = mergePreAuthorize(method, beanType);
        if (preAuthorize != null && PERMISSION_EXPRESSION.matcher(preAuthorize).find()) {
            return EndpointPermissionDeclaration.DECLARED;
        }

        if (hasAnnotation(method, Secured.class)
                || hasAnnotation(beanType, Secured.class)
                || hasAnnotation(method, RolesAllowed.class)
                || hasAnnotation(beanType, RolesAllowed.class)
                || hasAnnotation(method, RequireRole.class)
                || hasAnnotation(beanType, RequireRole.class)) {
            return EndpointPermissionDeclaration.HARDCODED_ROLE;
        }

        if (preAuthorize != null && ROLE_EXPRESSION.matcher(preAuthorize).find()) {
            return EndpointPermissionDeclaration.HARDCODED_ROLE;
        }

        if (preAuthorize != null && !preAuthorize.isBlank()) {
            // 기타 PreAuthorize 식 — 권한 코드 없으면 하드코딩 계열로 본다
            return EndpointPermissionDeclaration.HARDCODED_ROLE;
        }

        return EndpointPermissionDeclaration.NONE;
    }

    private static String mergePreAuthorize(Method method, Class<?> beanType) {
        List<String> parts = new ArrayList<>();
        PreAuthorize onMethod = method.getAnnotation(PreAuthorize.class);
        if (onMethod != null) {
            parts.add(onMethod.value());
        }
        PreAuthorize onClass = beanType.getAnnotation(PreAuthorize.class);
        if (onClass != null) {
            parts.add(onClass.value());
        }
        if (parts.isEmpty()) {
            return null;
        }
        return String.join(" ", parts);
    }

    private static boolean hasAnnotation(Method method, Class<? extends Annotation> type) {
        return method.getAnnotation(type) != null;
    }

    private static boolean hasAnnotation(Class<?> type, Class<? extends Annotation> annotation) {
        return type.getAnnotation(annotation) != null;
    }

    private static String handlerKey(Method method) {
        return method.getDeclaringClass().getSimpleName() + "#" + method.getName();
    }

    private static String buildReport(
            int total,
            Map<EndpointPermissionDeclaration, List<String>> byClass) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Endpoint permission declaration report (Phase-1)\n");
        sb.append("# enforce=").append(EndpointPermissionEnforceFlag.isEnforceEnabled())
                .append(" property=").append(EndpointPermissionEnforceFlag.SYSTEM_PROPERTY)
                .append('\n');
        sb.append("# totalHandlers=").append(total).append('\n');
        for (EndpointPermissionDeclaration d : EndpointPermissionDeclaration.values()) {
            sb.append("# ").append(d.name()).append("=").append(byClass.get(d).size()).append('\n');
        }
        sb.append('\n');
        for (EndpointPermissionDeclaration d : EndpointPermissionDeclaration.values()) {
            sb.append("## ").append(d.name()).append('\n');
            for (String line : byClass.get(d)) {
                sb.append(line).append('\n');
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /**
     * 전체 {@code @Controller}/{@code @RestController} 핸들러 수집.
     *
     * @return {@code "GET /path"} → HandlerMethod
     */
    static Map<String, HandlerMethod> collectAllHandlers() {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        try (GenericApplicationContext ctx = new GenericApplicationContext()) {
            for (BeanDefinition candidate : scanner.findCandidateComponents(BASE_PACKAGE)) {
                GenericBeanDefinition def = new GenericBeanDefinition();
                def.setBeanClassName(candidate.getBeanClassName());
                def.setLazyInit(true);
                ctx.registerBeanDefinition(candidate.getBeanClassName(), def);
            }
            ctx.refresh();
            RequestMappingHandlerMapping mapping = new RequestMappingHandlerMapping();
            mapping.setApplicationContext(ctx);
            mapping.setEmbeddedValueResolver(ctx.getEnvironment()::resolvePlaceholders);
            mapping.afterPropertiesSet();

            Map<String, HandlerMethod> result = new LinkedHashMap<>();
            for (Map.Entry<RequestMappingInfo, HandlerMethod> e : mapping.getHandlerMethods().entrySet()) {
                RequestMappingInfo info = e.getKey();
                String methods = info.getMethodsCondition().getMethods().isEmpty()
                        ? "ANY"
                        : info.getMethodsCondition().getMethods().stream()
                                .map(Enum::name)
                                .sorted()
                                .collect(Collectors.joining("|"));
                for (String path : info.getPatternValues()) {
                    result.put(methods + " " + path, e.getValue());
                }
            }
            return result;
        }
    }
}
