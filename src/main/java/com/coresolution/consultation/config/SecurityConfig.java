package com.coresolution.consultation.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.coresolution.core.constants.SecurityRoleConstants;
import com.coresolution.core.filter.TenantContextFilter;
import com.coresolution.core.util.TenantHostSubdomainUtil;
import com.coresolution.consultation.config.filter.ClientEventBackfillTokenAuthenticationFilter;
import com.coresolution.consultation.config.filter.JwtAuthenticationFilter;
import com.coresolution.consultation.config.security.BearerTokenAuthCsrfMatcher;
import com.coresolution.consultation.constant.AccountIntegrationApiPaths;
import com.coresolution.consultation.constant.ClientEventBackfillConstants;
import com.coresolution.consultation.constant.SessionManagementConstants;
import com.coresolution.consultation.constant.SystemTimeConstants;
import com.coresolution.consultation.service.portone.PortOneV2WebhookConstants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.ConcurrentSessionControlAuthenticationStrategy;
import org.springframework.security.web.authentication.session.RegisterSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Spring Security 설정 클래스
 *
 * <h3>공개 경로(permitAll) 인벤토리 — prod·dev 동일 30개 (2026-12-08)</h3>
 * <p>행마다 실제 호출 주체·사유. 「permitAll」만 적지 않는다. 레거시 {@code /api/admin/css-themes}·
 * SPA {@code /register|/tablet/register|/auth/register} 는 프론트/게이트웨이 담당으로 Spring Security
 * 공개면에서 제거해 dev와 통일했다.
 * {@code @PublicEndpoint} 사유는 핸들러별 실제 호출 사유로 기재하며, CSRF 면제 목록은
 * {@link #csrfIgnoredRequestMatchers()} 에서 관리한다(공개 permitAll 과 CSRF 면제는 별개).</p>
 * <ol>
 *   <li>OPTIONS /** — 브라우저 CORS preflight</li>
 *   <li>/actuator/health(**) — 로드밸런서·배포 헬스 프로브</li>
 *   <li>/actuator/info — 빌드/앱 메타 공개 조회</li>
 *   <li>/error — Spring 기본 오류 페이지 진입</li>
 *   <li>/v3/api-docs(**) — OpenAPI 문서 비로그인 조회</li>
 *   <li>/swagger-ui(**) — Swagger UI 정적·문서 UI</li>
 *   <li>/swagger-resources/**,/webjars/** — Swagger 리소스</li>
 *   <li>/api/v1/health(**) — 앱 레거시 헬스 컨트롤러</li>
 *   <li>GET SystemTimeConstants.API_PATH — 클라 시계 동기화</li>
 *   <li>/api/auth/** — 레거시 Kakao/Naver OAuth 콜백·로그인</li>
 *   <li>/api/v1/onboarding/** — 비로그인 Trinity 테넌트 온보딩(permitAll). CSRF ignore 는 공개 하위만
 *       (captcha·POST /requests·/requests/public/**·email-check·subdomain-check). OPS decision/retry 는 CSRF 유지.
 *       민감 하위는 선행 authenticated, OPS 처리는 /api/v1/ops/onboarding/** 인증·CSRF</li>
 *   <li>/api/v1/public/kr-public-data/** — 온보딩 신청자 공공데이터 프록시</li>
 *   <li>GET /api/v1/public/tenants/** — 센터 홈페이지 공개 상담상품·문의</li>
 *   <li>/api/v1/public/sct/** — SCT 초대/OTP 공개 플로우</li>
 *   <li>/s/** — SCT 숏링크 리다이렉트</li>
 *   <li>GET /api/v1/ops/plans/active|code/**|* — 비로그인 Trinity 온보딩 요금제 카탈로그</li>
 *   <li>/api/v1/auth/** — 로그인·회원가입·OTP·소셜 callback</li>
 *   <li>POST PortOne V2 웹훅 경로 — PortOne 콘솔 서명 검증 웹훅</li>
 *   <li>POST 계정통합 3경로 — 온보딩 이메일 인증·통합</li>
 *   <li>PublicCommonCodeRequestMatcher — 온보딩 비로그인 화면용 RISK_LEVEL/ONBOARDING_STATUS 화이트리스트 GET
 *       (그룹 미지정·ID·groups/list·/tenant 쿼리 조회는 인증)</li>
 *   <li>/api/v1/business-categories/** — 온보딩 업종 카탈로그</li>
 *   <li>/api/business-categories/** — 동일 업종 레거시 경로</li>
 *   <li>GET /api/v1/admin/css-themes/** — 로그인 전 화면 테마 로딩</li>
 *   <li>/legal/** — 크롤러·PG용 공개 법적 HTML</li>
 *   <li>/services(**) — 공개 서비스 안내 페이지</li>
 *   <li>/api/v1/mobile/app-version/check — 모바일 앱 강제업데이트 검사</li>
 *   <li>/api/v1/ops/auth/** — Ops 포털 로그인</li>
 *   <li>GET /api/v1/shop/catalog(**) — 비로그인 쇼핑 PLP/PDP</li>
 *   <li>GET /api/v1/files/shop-catalog-thumbnails/** — 카탈로그 썸네일</li>
 *   <li>GET /api/files/shop-catalog-thumbnails/** — 썸네일 레거시 경로</li>
 * </ol>
 *
 * @author MindGarden
 * @version 1.0.0
 * @since 2024-12-19
 */
@Slf4j
@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {
    
    private final SessionBasedAuthenticationFilter sessionBasedAuthenticationFilter;
    private final SessionCookieRenewalFilter sessionCookieRenewalFilter;
    @Autowired
    private Environment environment;
    
    private final TenantContextFilter tenantContextFilter;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    /** .dev 전용 — 공유 시크릿 헤더로 ROLE_CLIENT_EVENT_BACKFILL 부여(ROLE_OPS 아님). 비-dev 빈 없음. */
    @Autowired(required = false)
    private ClientEventBackfillTokenAuthenticationFilter clientEventBackfillTokenAuthenticationFilter;

    @Autowired(required = false)
    private HomepagePublicApiProperties homepagePublicApiProperties;
    
    public SecurityConfig(
            SessionBasedAuthenticationFilter sessionBasedAuthenticationFilter,
            SessionCookieRenewalFilter sessionCookieRenewalFilter,
            TenantContextFilter tenantContextFilter,
            JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.sessionBasedAuthenticationFilter = sessionBasedAuthenticationFilter;
        this.sessionCookieRenewalFilter = sessionCookieRenewalFilter;
        this.tenantContextFilter = tenantContextFilter;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }
    
    // 기존 세션 기반 인증 시스템 사용
    // Spring Security는 보안 강화 목적으로만 사용
    
    /**
     * SecurityFilterChain 설정 (환경별 보안 설정)
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            // CORS 설정 - 모든 요청에 대해 허용
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            
            // UsernamePasswordAuthenticationFilter 앞 커스텀 필터 — 동일 앵커에 등록 시 마지막 등록이 요청 최초 실행.
            // 요청 순서: (BackfillToken?) → Jwt → TenantContext → SessionBased → UsernamePassword
            .addFilterBefore(sessionBasedAuthenticationFilter,
                org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(tenantContextFilter,
                org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(jwtAuthenticationFilter,
                org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class);
        if (clientEventBackfillTokenAuthenticationFilter != null) {
            // 유효 시크릿이면 ROLE_CLIENT_EVENT_BACKFILL 설정(세션/JWT 보다 앞). ROLE_OPS 부여 금지.
            http.addFilterBefore(
                    clientEventBackfillTokenAuthenticationFilter,
                    org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class);
        }
        http
            // SessionCookieRenewalFilter: 인증 완료 후 JSESSIONID 쿠키 Max-Age 슬라이딩 갱신
            .addFilterAfter(sessionCookieRenewalFilter, SessionBasedAuthenticationFilter.class);
        
        // 환경별 보안 설정
        if (isProductionEnvironment()) {
            // 운영 환경: 보안 강화
            http
                // CSRF 활성화 (운영 환경에서는 보안 필수)
                // 단, Bearer 토큰 인증(모바일/SDK)은 OWASP·Spring Security 권고에 따라
                // stateless 인증이므로 CSRF 면제. 웹 프론트(세션 쿠키)는 그대로 보호.
                .csrf(csrf -> csrf
                    .csrfTokenRepository(csrfTokenRepository())
                    .ignoringRequestMatchers(csrfIgnoredRequestMatchers())
                )
                
                // 세션 관리 활성화 (동시 세션: SessionManagementConstants SSOT, 환경별)
                .sessionManagement(session -> session
                    .sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.IF_REQUIRED)
                    .maximumSessions(resolveMaxConcurrentSessions())
                    .maxSessionsPreventsLogin(false) // 초과 시 기존 세션 만료
                    .sessionRegistry(sessionRegistry())
                )
                
                // API 엔드포인트별 권한 설정
                // PR-3d (2026-06-14): anyRequest().authenticated() 전환 — Public 화이트리스트 외 전부 인증 필수.
                // 기존 명시적 .authenticated() 매처는 컨트롤러별 명세를 보존하기 위해 유지(2중 방어선).
                .authorizeHttpRequests(authz -> authz
                    // CORS preflight 요청 허용 (모든 환경)
                    .requestMatchers(org.springframework.http.HttpMethod.OPTIONS, "/**").permitAll()
                    // 시스템·관측성 공개 엔드포인트 (PR-3d 추가)
                    .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                    .requestMatchers("/actuator/info").permitAll()
                    .requestMatchers("/error").permitAll()
                    // OpenAPI / Swagger UI (선택, 운영 노출 정책에 따라 비활성 가능)
                    .requestMatchers("/v3/api-docs", "/v3/api-docs/**").permitAll()
                    .requestMatchers("/swagger-ui", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                    .requestMatchers("/swagger-resources/**", "/webjars/**").permitAll()
                    // 시스템 헬스 엔드포인트(레거시 /api/v1/health 컨트롤러)
                    .requestMatchers("/api/v1/health", "/api/v1/health/**").permitAll()
                    // 서버 시각만 반환. 인증·테넌트 불필요 (PublicApiPathPolicy·Jwt shouldNotFilter 와 같은 경로)
                    .requestMatchers(HttpMethod.GET, SystemTimeConstants.API_PATH).permitAll()
                    .requestMatchers("/api/auth/**").permitAll()
                    // 온보딩: 민감 경로를 permitAll 보다 먼저 authenticated (defense-in-depth).
                    // JWT shouldNotFilter 가 /api/v1/onboarding/ 전체를 스킵하므로 공개 prefix 민감 경로는
                    // 세션 미인증 시 항상 401(fail-closed). OPS 트래픽은 /api/v1/ops/onboarding/** 사용.
                    // 컨트롤러 requireOps() 는 역할 가드(2중 방어선).
                    .requestMatchers(HttpMethod.GET, "/api/v1/onboarding/requests/pending").authenticated()
                    .requestMatchers(HttpMethod.GET, "/api/v1/onboarding/requests/count").authenticated()
                    .requestMatchers(HttpMethod.GET, "/api/v1/onboarding/requests").authenticated()
                    .requestMatchers(HttpMethod.GET, "/api/v1/onboarding/requests/{id:\\d+}").authenticated()
                    .requestMatchers(HttpMethod.GET,
                        "/api/v1/onboarding/requests/{id:\\d+}/processing-status").authenticated()
                    .requestMatchers(HttpMethod.POST,
                        "/api/v1/onboarding/requests/{id:\\d+}/decision").authenticated()
                    .requestMatchers(HttpMethod.POST,
                        "/api/v1/onboarding/requests/{id:\\d+}/retry").authenticated()
                    .requestMatchers(HttpMethod.POST,
                        "/api/v1/onboarding/requests/{id:\\d+}/retry-initialization").authenticated()
                    // PUT by id 는 permitAll 보다 먼저. 미인증 호출자가 id 를 추측해 요청명을 바꾸지 못하게 한다.
                    // 이 prefix 는 JWT·세션 필터가 스킵하므로 세션이 있어도 여기서 401(fail-closed).
                    // 운영자 수정은 /api/v1/ops/onboarding/** (authenticated + requireOps).
                    .requestMatchers(HttpMethod.PUT,
                        "/api/v1/onboarding/requests/{id:\\d+}").authenticated()
                    // 공개 온보딩: captcha·POST create·public 조회·email/subdomain-check
                    .requestMatchers("/api/v1/onboarding/**").permitAll()
                    // 비로그인 온보딩 신청자용 공공데이터 프록시. 인증 경로는 /api/v1/kr-public-data/**
                    .requestMatchers("/api/v1/public/kr-public-data/**").permitAll()
                    // 센터 홈페이지 공개 테넌트 API (상담 상품·문의 등)
                    .requestMatchers(HttpMethod.GET, "/api/v1/public/tenants/**").permitAll()
                    // SCT OTP 평문 peek 는 공개 permitAll 보다 먼저 차단(.dev 관리자 경로로만 제공).
                    .requestMatchers(HttpMethod.GET,
                        "/api/v1/public/sct/*/identity/otp/dev-code").denyAll()
                    .requestMatchers("/api/v1/public/sct/**").permitAll()
                    .requestMatchers("/s/**").permitAll()
                    // /api/v1/ops/onboarding/** permitAll 제거 — /api/v1/ops/** authenticated 적용
                    // 비로그인 Trinity 온보딩 요금제 카탈로그 GET 만 공개 (POST/PUT/DELETE 는 ops authenticated)
                    .requestMatchers(HttpMethod.GET,
                        "/api/v1/ops/plans/active",
                        "/api/v1/ops/plans/code/**",
                        "/api/v1/ops/plans/*"
                    ).permitAll()
                    // 인증 API는 허용 (로그인/회원가입/소셜 callback/SMS OTP 등)
                    .requestMatchers("/api/v1/auth/**").permitAll()
                    // PortOne 콘솔이 서명 검증 웹훅 POST (하위 webhooks/** 와일드카드 금지)
                    .requestMatchers(HttpMethod.POST, PortOneV2WebhookConstants.WEBHOOK_REQUEST_PATH).permitAll()
                    // 계정 통합 API는 허용 (온보딩 이메일 인증 등)
                    .requestMatchers(HttpMethod.POST, AccountIntegrationApiPaths.PUBLIC_SEND_VERIFICATION_CODE,
                        AccountIntegrationApiPaths.PUBLIC_VERIFY_CODE, AccountIntegrationApiPaths.PUBLIC_INTEGRATE).permitAll()
                    // 공통코드: 비로그인 GET 은 화이트리스트 그룹(PublicApiPathPolicy)만. 그 외 조회·쓰기는 anyRequest 인증 + 컨트롤러 권한 가드
                    .requestMatchers(new PublicCommonCodeRequestMatcher()).permitAll()
                    // 업종 카테고리 API는 허용 (온보딩에서 사용)
                    // 표준화 원칙: 온보딩 프로세스는 로그인 전 접근이 필요하므로 공개 API로 설정
                    .requestMatchers("/api/v1/business-categories/**").permitAll()
                    .requestMatchers("/api/business-categories/**").permitAll() // 레거시 경로 지원 (하위 호환성)
                    // CSS 테마 조회(GET)만 공개 — 로그인 전 화면 테마 로딩. 저장·삭제는 anyRequest 인증 + 컨트롤러 본사 Ops 가드
                    // 레거시 /api/admin/css-themes·SPA /register 경로는 프론트/게이트웨이 담당, Spring Security 공개면 축소(dev와 통일)
                    .requestMatchers(HttpMethod.GET, "/api/v1/admin/css-themes/**").permitAll()
                    // 크롤러용 공개 법적 HTML (terms/privacy/products)
                    .requestMatchers("/legal/**").permitAll()
                    .requestMatchers("/services", "/services/**").permitAll()
                    // BW-1 mobile: 버전 검사는 로그인 전 공개
                    .requestMatchers("/api/v1/mobile/app-version/check").permitAll()
                    // Ops Portal 인증 API는 허용
                    .requestMatchers("/api/v1/ops/auth/**").permitAll()
                    // 공개 쇼핑 카탈로그(PLP·PDP) — /api/v1/clients/** 는 열지 않음
                    .requestMatchers(HttpMethod.GET, "/api/v1/shop/catalog", "/api/v1/shop/catalog/**")
                        .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/files/shop-catalog-thumbnails/**")
                        .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/files/shop-catalog-thumbnails/**")
                        .permitAll()
                    // Tenant PG mutating — ROLE_OPS (URL-level; controller @PreAuthorize 와 이중 방어). GET은 ROLE_ADMIN 유지.
                    .requestMatchers(HttpMethod.POST, "/api/v1/tenants/*/pg-configurations")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    .requestMatchers(HttpMethod.PUT, "/api/v1/tenants/*/pg-configurations/*")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/tenants/*/pg-configurations/*/test-mode")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/tenants/*/pg-configurations/*/webhook-secret")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/tenants/*/pg-configurations/*")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    .requestMatchers(HttpMethod.POST, "/api/v1/tenants/*/pg-configurations/*/test-connection")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    // P0 보안(2026-10-03): 테넌트 경로 복호화 엔드포인트 제거 — 재등장 시에도 차단
                    .requestMatchers(HttpMethod.POST, "/api/v1/tenants/*/pg-configurations/*/decrypt-keys")
                        .denyAll()
                    // P0 보안(2026-10-03): PG 설정 조회도 ADMIN 전용 (내담자·상담사·사무원 차단)
                    .requestMatchers(HttpMethod.GET, "/api/v1/tenants/*/pg-configurations")
                        .hasAuthority(SecurityRoleConstants.ROLE_ADMIN)
                    // ===== 명시적 .authenticated() 매처 (2중 방어선; 컨트롤러 가드와 정합) =====
                    .requestMatchers("/api/system-notifications/**").authenticated()
                    .requestMatchers("/api/v1/notifications/**").authenticated()
                    .requestMatchers("/api/consultation-messages/**").authenticated()
                    .requestMatchers("/api/client/**").authenticated()
                    .requestMatchers("/api/admin/**").authenticated()
                    .requestMatchers("/api/v1/admin/**").authenticated()
                    .requestMatchers("/api/erp/**").authenticated()
                    .requestMatchers("/api/v1/erp/**").authenticated()
                    .requestMatchers("/api/schedules/**").authenticated()
                    .requestMatchers("/api/v1/schedules/**").authenticated()
                    .requestMatchers("/api/payments/**").authenticated()
                    // 보안 라운드 2 (2026-06-03): 결제 API v1 전체에 명시적 매트릭스 가드 추가.
                    .requestMatchers("/api/v1/payments/**").authenticated()
                    // 회기 추가/연장 요청 API: 결제 금액·결제 참조가 응답에 포함되므로 매트릭스도 명시적으로 인증 필수.
                    .requestMatchers("/api/v1/admin/session-extensions/**").authenticated()
                    .requestMatchers("/api/v1/clients/**").authenticated()
                    .requestMatchers("/api/v1/psycho-education/**").authenticated()
                    .requestMatchers("/api/v1/mind-weather/**").authenticated()
                    .requestMatchers("/api/v1/mood-journals/**").authenticated()
                    .requestMatchers("/api/v1/self-assessments/**").authenticated()
                    .requestMatchers("/api/v1/community/**").authenticated()
                    .requestMatchers("/api/v1/mobile/**").authenticated()
                    .requestMatchers("/api/consultant/**").authenticated()
                    .requestMatchers("/api/v1/consultants/**").authenticated()
                    .requestMatchers("/api/v1/healing-contents/**").authenticated()
                    .requestMatchers("/api/v1/meditations/**").authenticated()
                    .requestMatchers("/api/v1/ops/**").authenticated()
                    // PR-3d: 매트릭스 미정의 경로는 모두 인증 필수 (B8 보안 회귀 차단)
                    .anyRequest().authenticated()
                )
                // 인증/권한 오류 처리 핸들러 설정
                .exceptionHandling(ex -> ex
                    .authenticationEntryPoint(customAuthenticationEntryPoint())
                    .accessDeniedHandler(customAccessDeniedHandler())
                );
        } else {
            // 개발 환경: 운영과 동일한 CSRF 정책 (ignore 목록만 공유, 면제 확대 금지)
            http
                .csrf(csrf -> csrf
                    .csrfTokenRepository(csrfTokenRepository())
                    .ignoringRequestMatchers(csrfIgnoredRequestMatchers())
                )
                
                // 세션 관리 활성화 (매칭 생성 등을 위해)
                .sessionManagement(session -> session
                    .sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.IF_REQUIRED)
                )
                
                // PR-3d (2026-06-14): dev 프로파일도 anyRequest().authenticated() 로 통일.
                // 운영과 dev 가 동일한 보안 매트릭스를 사용해야 회귀(개발에서만 통과) 차단이 쉽다.
                .authorizeHttpRequests(authz -> authz
                    // CORS preflight 요청 허용
                    .requestMatchers(org.springframework.http.HttpMethod.OPTIONS, "/**").permitAll()
                    // 시스템·관측성 공개 엔드포인트 (PR-3d 추가)
                    .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                    .requestMatchers("/actuator/info").permitAll()
                    .requestMatchers("/error").permitAll()
                    // OpenAPI / Swagger UI
                    .requestMatchers("/v3/api-docs", "/v3/api-docs/**").permitAll()
                    .requestMatchers("/swagger-ui", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                    .requestMatchers("/swagger-resources/**", "/webjars/**").permitAll()
                    // 시스템 헬스 엔드포인트
                    .requestMatchers("/api/v1/health", "/api/v1/health/**").permitAll()
                    // 서버 시각만 반환. 인증·테넌트 불필요 (PublicApiPathPolicy·Jwt shouldNotFilter 와 같은 경로)
                    .requestMatchers(HttpMethod.GET, SystemTimeConstants.API_PATH).permitAll()
                    // 온보딩: 민감 경로를 permitAll 보다 먼저 authenticated (defense-in-depth).
                    // JWT shouldNotFilter 가 /api/v1/onboarding/ 전체를 스킵하므로 공개 prefix 민감 경로는
                    // 세션 미인증 시 항상 401(fail-closed). OPS 트래픽은 /api/v1/ops/onboarding/** 사용.
                    // 컨트롤러 requireOps() 는 역할 가드(2중 방어선).
                    .requestMatchers(HttpMethod.GET, "/api/v1/onboarding/requests/pending").authenticated()
                    .requestMatchers(HttpMethod.GET, "/api/v1/onboarding/requests/count").authenticated()
                    .requestMatchers(HttpMethod.GET, "/api/v1/onboarding/requests").authenticated()
                    .requestMatchers(HttpMethod.GET, "/api/v1/onboarding/requests/{id:\\d+}").authenticated()
                    .requestMatchers(HttpMethod.GET,
                        "/api/v1/onboarding/requests/{id:\\d+}/processing-status").authenticated()
                    .requestMatchers(HttpMethod.POST,
                        "/api/v1/onboarding/requests/{id:\\d+}/decision").authenticated()
                    .requestMatchers(HttpMethod.POST,
                        "/api/v1/onboarding/requests/{id:\\d+}/retry").authenticated()
                    .requestMatchers(HttpMethod.POST,
                        "/api/v1/onboarding/requests/{id:\\d+}/retry-initialization").authenticated()
                    // PUT by id 는 permitAll 보다 먼저. 미인증 호출자가 id 를 추측해 요청명을 바꾸지 못하게 한다.
                    .requestMatchers(HttpMethod.PUT,
                        "/api/v1/onboarding/requests/{id:\\d+}").authenticated()
                    // 공개 온보딩: captcha·POST create·public 조회·email/subdomain-check
                    .requestMatchers("/api/v1/onboarding/**").permitAll()
                    // 비로그인 온보딩 신청자용 공공데이터 프록시. 인증 경로는 /api/v1/kr-public-data/**
                    .requestMatchers("/api/v1/public/kr-public-data/**").permitAll()
                    // 센터 홈페이지 공개 테넌트 API (상담 상품·문의 등)
                    .requestMatchers(HttpMethod.GET, "/api/v1/public/tenants/**").permitAll()
                    // SCT OTP 평문 peek 는 공개 permitAll 보다 먼저 차단(.dev 관리자 경로로만 제공).
                    .requestMatchers(HttpMethod.GET,
                        "/api/v1/public/sct/*/identity/otp/dev-code").denyAll()
                    .requestMatchers("/api/v1/public/sct/**").permitAll()
                    .requestMatchers("/s/**").permitAll()
                    // /api/v1/ops/onboarding/** permitAll 제거 — /api/v1/ops/** authenticated 적용
                    // 비로그인 Trinity 온보딩 요금제 카탈로그 GET 만 공개 (POST/PUT/DELETE 는 ops authenticated)
                    .requestMatchers(HttpMethod.GET,
                        "/api/v1/ops/plans/active",
                        "/api/v1/ops/plans/code/**",
                        "/api/v1/ops/plans/*"
                    ).permitAll()
                    // Ops Portal 인증 API는 허용
                    .requestMatchers("/api/v1/ops/auth/**").permitAll()
                    // 레거시 Kakao/Naver OAuth 콜백은 /api/auth/** (콘솔 redirect_uri·OAuth2Controller dual-mount)
                    .requestMatchers("/api/auth/**").permitAll()
                    // 인증 API는 허용
                    .requestMatchers("/api/v1/auth/**").permitAll()
                    // PortOne 콘솔이 서명 검증 웹훅 POST (하위 webhooks/** 와일드카드 금지)
                    .requestMatchers(HttpMethod.POST, PortOneV2WebhookConstants.WEBHOOK_REQUEST_PATH).permitAll()
                    // 계정 통합 API는 허용 (온보딩 이메일 인증 등)
                    .requestMatchers(HttpMethod.POST, AccountIntegrationApiPaths.PUBLIC_SEND_VERIFICATION_CODE,
                        AccountIntegrationApiPaths.PUBLIC_VERIFY_CODE, AccountIntegrationApiPaths.PUBLIC_INTEGRATE).permitAll()
                    // 공통코드: 비로그인 GET 은 화이트리스트 그룹(PublicApiPathPolicy)만. 그 외 조회·쓰기는 anyRequest 인증 + 컨트롤러 권한 가드
                    .requestMatchers(new PublicCommonCodeRequestMatcher()).permitAll()
                    // 업종 카테고리 API는 허용 (온보딩에서 사용)
                    .requestMatchers("/api/v1/business-categories/**").permitAll()
                    .requestMatchers("/api/business-categories/**").permitAll() // 레거시 경로 지원 (하위 호환성)
                    // CSS 테마 조회(GET)만 공개 — 로그인 전 화면 테마 로딩. 저장·삭제는 anyRequest 인증 + 컨트롤러 본사 Ops 가드
                    // 레거시 /api/admin/css-themes·SPA /register 경로는 프론트/게이트웨이 담당, Spring Security 공개면 축소(prod와 통일)
                    .requestMatchers(HttpMethod.GET, "/api/v1/admin/css-themes/**").permitAll()
                    // client_event 백필(.dev): ROLE_CLIENT_EVENT_BACKFILL(시크릿) 또는 ROLE_OPS(세션/JWT).
                    // 시크릿 필터는 ROLE_OPS 를 부여하지 않음. 센터 ROLE_ADMIN 교차 백필 차단.
                    .requestMatchers(HttpMethod.POST, ClientEventBackfillConstants.API_PATH)
                        .hasAnyAuthority(
                                SecurityRoleConstants.ROLE_CLIENT_EVENT_BACKFILL,
                                SecurityRoleConstants.ROLE_OPS)
                    // 크롤러용 공개 법적 HTML (terms/privacy/products)
                    .requestMatchers("/legal/**").permitAll()
                    .requestMatchers("/services", "/services/**").permitAll()
                    // BW-1 mobile: 버전 검사는 로그인 전 공개
                    .requestMatchers("/api/v1/mobile/app-version/check").permitAll()
                    // 공개 쇼핑 카탈로그(PLP·PDP) — /api/v1/clients/** 는 열지 않음
                    .requestMatchers(HttpMethod.GET, "/api/v1/shop/catalog", "/api/v1/shop/catalog/**")
                        .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/files/shop-catalog-thumbnails/**")
                        .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/files/shop-catalog-thumbnails/**")
                        .permitAll()
                    // Tenant PG mutating — ROLE_OPS (URL-level; controller @PreAuthorize 와 이중 방어). GET은 ROLE_ADMIN 유지.
                    .requestMatchers(HttpMethod.POST, "/api/v1/tenants/*/pg-configurations")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    .requestMatchers(HttpMethod.PUT, "/api/v1/tenants/*/pg-configurations/*")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/tenants/*/pg-configurations/*/test-mode")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/tenants/*/pg-configurations/*/webhook-secret")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/tenants/*/pg-configurations/*")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    .requestMatchers(HttpMethod.POST, "/api/v1/tenants/*/pg-configurations/*/test-connection")
                        .hasAuthority(SecurityRoleConstants.ROLE_OPS)
                    // P0 보안(2026-10-03): 테넌트 경로 복호화 엔드포인트 제거 — 재등장 시에도 차단
                    .requestMatchers(HttpMethod.POST, "/api/v1/tenants/*/pg-configurations/*/decrypt-keys")
                        .denyAll()
                    // P0 보안(2026-10-03): PG 설정 조회도 ADMIN 전용 (내담자·상담사·사무원 차단)
                    .requestMatchers(HttpMethod.GET, "/api/v1/tenants/*/pg-configurations")
                        .hasAuthority(SecurityRoleConstants.ROLE_ADMIN)
                    // ===== 명시적 .authenticated() 매처 (2중 방어선; 컨트롤러 가드와 정합) =====
                    .requestMatchers("/api/v1/payments/**").authenticated()
                    .requestMatchers("/api/v1/admin/session-extensions/**").authenticated()
                    .requestMatchers("/api/v1/clients/**").authenticated()
                    .requestMatchers("/api/v1/admin/content/**").authenticated() // BW-3 admin content
                    .requestMatchers("/api/v1/admin/wellness/mind-weather/**").authenticated() // BW-6
                    .requestMatchers("/api/v1/admin/wellness/mind-garden/**").authenticated() // BW-6
                    .requestMatchers("/api/v1/healing-contents/**").authenticated()
                    .requestMatchers("/api/v1/meditations/**").authenticated()
                    .requestMatchers("/api/v1/psycho-education/**").authenticated()
                    .requestMatchers("/api/v1/mind-weather/**").authenticated()
                    .requestMatchers("/api/v1/mood-journals/**").authenticated()
                    .requestMatchers("/api/v1/self-assessments/**").authenticated()
                    .requestMatchers("/api/v1/community/**").authenticated()
                    .requestMatchers("/api/v1/mobile/**").authenticated()
                    .requestMatchers("/api/consultant/**").authenticated()
                    .requestMatchers("/api/v1/consultants/**").authenticated()
                    .requestMatchers("/api/v1/ops/**").authenticated()
                    // PR-3d: 매트릭스 미정의 경로는 모두 인증 필수 (운영·개발 동일 정책)
                    .anyRequest().authenticated()
                )
                // 인증/권한 오류 처리 핸들러 설정
                .exceptionHandling(ex -> ex
                    .authenticationEntryPoint(customAuthenticationEntryPoint())
                    .accessDeniedHandler(customAccessDeniedHandler())
                );
        }
        
        return http.build();
    }
    
    /**
     * 운영 CSRF 면제 매처 목록. 관리자 상태 변경 API({@code /api/v1/admin/**})는 포함하지 않는다.
     *
     * <p>면제하지 않는 경로(정당 사유 없음 — 세션 쿠키 SPA 는 {@code X-XSRF-TOKEN} 송신):
     * 레거시 {@code /api/admin/mappings/**}, 재무 거래 DELETE({@code /api/erp/finance/transactions/**},
     * {@code /api/v1/erp/finance/transactions/**}), {@code /api/v1/ops/onboarding/**}
     * (운영 포털은 Bearer — {@link BearerTokenAuthCsrfMatcher} 로 처리).</p>
     *
     * @return CSRF 검사에서 제외할 요청 매처
     */
    public static RequestMatcher[] csrfIgnoredRequestMatchers() {
        return new RequestMatcher[] {
            new BearerTokenAuthCsrfMatcher(),
            new AntPathRequestMatcher("/api/auth/**"),
            new AntPathRequestMatcher("/api/v1/auth/**"),
            new AntPathRequestMatcher(AccountIntegrationApiPaths.BASE + "/**"),
            // 공개 온보딩만 CSRF 면제(확대 금지). OPS alias decision/retry 등은 세션 CSRF 적용.
            // /api/v1/ops/onboarding/** 는 Bearer matcher 로 처리(세션이면 CSRF 유지).
            new AntPathRequestMatcher("/api/v1/onboarding/captcha/**"),
            new AntPathRequestMatcher("/api/v1/onboarding/requests", HttpMethod.POST.name()),
            new AntPathRequestMatcher("/api/v1/onboarding/requests/public/**"),
            new AntPathRequestMatcher("/api/v1/onboarding/email-check"),
            new AntPathRequestMatcher("/api/v1/onboarding/subdomain-check"),
            new AntPathRequestMatcher("/api/v1/public/kr-public-data/**"),
            new AntPathRequestMatcher("/api/v1/public/tenants/**"),
            new AntPathRequestMatcher("/api/v1/public/sct/**"),
            new AntPathRequestMatcher("/api/v1/ops/auth/**"),
            // PortOne V2 웹훅만 CSRF 면제(확대 금지 — permitAll 과 동일 경로로 축소)
            new AntPathRequestMatcher(
                    PortOneV2WebhookConstants.WEBHOOK_REQUEST_PATH, HttpMethod.POST.name())
        };
    }

    /**
     * 운영 환경 여부 확인. 활성 Spring 프로파일({@code prod} / {@code production})만 단일 기준으로 사용한다.
     *
     * @return {@code prod} 또는 {@code production} 프로파일이 활성이면 true
     */
    private boolean isProductionEnvironment() {
        return Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> "prod".equals(p) || "production".equals(p));
    }

    /**
     * Spring ConcurrentSession 상한.
     *
     * <p>테넌트 {@code duplicate-login.allowed=true} 와 충돌하지 않도록
     * {@link SessionManagementConstants#MAX_CONCURRENT_SESSIONS_SPRING_CEILING}(-1 무제한)을 사용한다.
     * 실효 중복 로그인 정책 SSOT 는 테넌트 system_config + {@code AuthServiceImpl#checkDuplicateLogin}.
     * 레거시 참고값: {@link SessionManagementConstants#MAX_CONCURRENT_SESSIONS_PRODUCTION} /
     * {@link SessionManagementConstants#MAX_CONCURRENT_SESSIONS_DEVELOPMENT}.
     *
     * @return Spring ConcurrentSession 상한 (-1 = 무제한)
     */
    private int resolveMaxConcurrentSessions() {
        return SessionManagementConstants.MAX_CONCURRENT_SESSIONS_SPRING_CEILING;
    }
    
    // 참고: 현재는 세션 기반 인증을 사용하고 있음
    // JWT 인증이 필요한 경우 JwtAuthenticationFilter를 구현하여 사용
    
    /**
     * CORS 설정 (환경별 설정)
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        
        // 환경별 CORS 설정
        String[] activeProfiles = environment.getActiveProfiles();
        boolean isLocal = activeProfiles.length == 0 || Arrays.asList(activeProfiles).contains("local");
        boolean isDev = Arrays.asList(activeProfiles).contains("dev");
        boolean isProd = Arrays.asList(activeProfiles).contains("prod");
        
        // 디버깅: 현재 프로파일 로그 출력
        log.info("🔧 Active Profiles: {}", Arrays.toString(activeProfiles));
        log.info("🔧 isLocal: {}, isDev: {}, isProd: {}", isLocal, isDev, isProd);
        
        if (isProd) {
            log.info("🌐 CORS 설정: 운영 환경 - 프로덕션 도메인 + 서브도메인 허용 (비운영 호스트 제외)");
            // 운영: 와일드카드 *.core-solution.co.kr 는 mindgarden-dev / *.dev.core-solution 에도 매칭되므로
            // TenantHostSubdomainUtil 로 비운영 Origin 을 checkOrigin 단계에서 거부한다.
            // (Spring OriginPattern 만으로는 부정 매칭이 어렵다.)
            configuration = createProductionCorsConfiguration();
            configuration.setAllowedOriginPatterns(Arrays.asList(
                "https://*.core-solution.co.kr",  // 서브도메인 패턴 (비운영은 checkOrigin 에서 제외)
                "http://*.core-solution.co.kr",
                "https://core-solution.co.kr",    // 기본 도메인도 명시적으로 허용
                "http://core-solution.co.kr",
                "https://*.e-trinity.co.kr",
                "http://*.e-trinity.co.kr",
                "https://e-trinity.co.kr",        // apex (와일드카드 *.e-trinity.co.kr 미매칭)
                "http://e-trinity.co.kr",
                "https://apply.e-trinity.co.kr",
                "http://apply.e-trinity.co.kr",
                "https://ops.e-trinity.co.kr",
                "http://ops.e-trinity.co.kr"
            ));
        } else if (isDev) {
            log.info("🌐 CORS 설정: 개발 환경 - 개발 도메인 + 서브도메인 + localhost 허용");
            // 개발: 실제 개발 도메인들 + 서브도메인 패턴 + localhost
            // 서브도메인 패턴 사용 (예: *.dev.core-solution.co.kr, *.dev.e-trinity.co.kr 등)
            List<String> devOriginPatterns = new ArrayList<>(Arrays.asList(
                "https://*.dev.core-solution.co.kr",  // 서브도메인 패턴 (mindgarden.dev.core-solution.co.kr 등)
                "http://*.dev.core-solution.co.kr",
                "https://dev.core-solution.co.kr",    // 기본 도메인도 명시적으로 허용
                "http://dev.core-solution.co.kr",
                "https://*.dev.e-trinity.co.kr",
                "http://*.dev.e-trinity.co.kr",
                "https://dev.e-trinity.co.kr",        // apex (와일드카드 *.dev.e-trinity.co.kr 미매칭)
                "http://dev.e-trinity.co.kr",
                "https://apply.dev.e-trinity.co.kr",
                "http://apply.dev.e-trinity.co.kr",
                "https://ops.dev.e-trinity.co.kr",
                "http://ops.dev.e-trinity.co.kr",
                "http://localhost:3000",
                "http://localhost:3001",
                "http://localhost:4300"  // Ops Portal 프론트엔드
            ));
            // Cloudflare 프록시 별칭: tenant.host-aliases / TENANT_HOST_ALIASES (yml 기본값 포함)
            // — CORS_ALLOWED_ORIGINS 가 비어 있어도 별칭 호스트를 exact origin 으로 합류.
            // Spring Environment 프로퍼티를 직접 읽어 TenantHostAliasesInitializer PostConstruct 레이스를 피한다.
            mergeTenantHostAliasOriginsFromEnvironment(devOriginPatterns);
            // 선택적 추가 exact origin (CORS_ALLOWED_ORIGINS)
            mergeCorsAllowedOriginsFromEnv(devOriginPatterns);
            configuration.setAllowedOriginPatterns(devOriginPatterns);
            log.info("🌐 CORS 허용 OriginPatterns (dev): {}", devOriginPatterns);
        } else {
            // 로컬: localhost 명시적으로 허용 (와일드카드와 credentials 충돌 방지)
            log.info("🌐 CORS 설정: 로컬 환경 - localhost 허용");
            List<String> allowedOrigins = Arrays.asList(
                "http://localhost:3000",
                "http://localhost:3001",
                "http://localhost:4300",  // Ops Portal 프론트엔드
                "http://127.0.0.1:3000",
                "http://127.0.0.1:3001",
                "http://127.0.0.1:4300"   // Ops Portal 프론트엔드
            );
            configuration.setAllowedOrigins(allowedOrigins);
            log.info("🌐 CORS 허용 Origins: {}", allowedOrigins);
        }
        
        // 허용할 HTTP 메서드 설정
        List<String> allowedMethods = Arrays.asList(
            "GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"
        );
        configuration.setAllowedMethods(allowedMethods);
        log.info("🌐 CORS 허용 Methods: {}", allowedMethods);
        
        // 허용할 헤더 설정 (보안 강화)
        // CORS preflight 요청을 위해 모든 헤더 허용 (개발 환경)
        if (isLocal) {
            configuration.setAllowedHeaders(Arrays.asList("*"));
            log.info("🌐 CORS 허용 Headers: * (로컬 환경 - 모든 헤더 허용)");
        } else {
            configuration.setAllowedHeaders(Arrays.asList(
                "Authorization",
                "Content-Type",
                "X-Requested-With",
                "Accept",
                "Origin",
                "Access-Control-Request-Method",
                "Access-Control-Request-Headers",
                "Cache-Control",
                "Pragma",
                "X-XSRF-TOKEN",  // CSRF 토큰 헤더 추가
                "X-CSRF-TOKEN",  // CSRF 토큰 헤더 추가 (프론트엔드에서 사용)
                "_csrf",         // CSRF 파라미터 추가
                "Cookie",        // 쿠키 헤더 추가
                "Set-Cookie",    // Set-Cookie 헤더 추가
                "X-Actor-Id",    // Ops Portal Actor ID 헤더 추가
                "X-Actor-Role"   // Ops Portal Actor Role 헤더 추가
            ));
        }
        
        // 인증 정보 포함 허용
        configuration.setAllowCredentials(true);
        log.info("🌐 CORS AllowCredentials: true");
        
        // 노출할 헤더 설정
        List<String> exposedHeaders = Arrays.asList(
            "Authorization",
            "Access-Control-Allow-Origin",
            "Access-Control-Allow-Credentials",
            "Set-Cookie"  // 세션 쿠키 노출 허용
        );
        configuration.setExposedHeaders(exposedHeaders);
        log.info("🌐 CORS ExposedHeaders: {}", exposedHeaders);
        
        // Preflight 요청 캐시 시간 (초)
        long maxAge = isProductionEnvironment() ? 3600L : 0L;
        configuration.setMaxAge(maxAge);
        log.info("🌐 CORS MaxAge: {} 초", maxAge);
        
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();

        // OAuth callback (Apple form_post 등) 전용 CORS 우회.
        // - Apple SIWA 는 동의 후 https://appleid.apple.com 에서 form_post 로 콜백을 보내며,
        //   Safari 는 Origin: null 로 보낸다. 기본 /** 화이트리스트는 이 origin 들을 허용하지 않으므로
        //   Spring DefaultCorsProcessor 가 403 + "Invalid CORS request" 본문으로 거부 → 컨트롤러 도달 불가.
        // - 본 정책은 Apple 등 콜백 path 에 한해 origin 검증을 우회하고 credentials/cookie 동봉을 막는다.
        // - 구체 path 를 먼저 등록해야 UrlBasedCorsConfigurationSource 매치 우선순위가 안전하다.
        CorsConfiguration callbackConfig = new CorsConfiguration();
        callbackConfig.setAllowedOriginPatterns(Arrays.asList("*"));
        callbackConfig.setAllowedMethods(Arrays.asList("GET", "POST", "OPTIONS"));
        callbackConfig.setAllowedHeaders(Arrays.asList("*"));
        callbackConfig.setAllowCredentials(false);
        callbackConfig.setMaxAge(0L);

        source.registerCorsConfiguration("/api/v1/auth/*/callback", callbackConfig);
        source.registerCorsConfiguration("/api/auth/*/callback", callbackConfig);
        source.registerCorsConfiguration("/api/v1/auth/oauth/*/callback", callbackConfig);
        source.registerCorsConfiguration("/api/v1/auth/oauth2/callback", callbackConfig);
        log.info("✅ OAuth callback CORS 우회 등록: /api/(v1/)?auth/*/callback, /api/v1/auth/oauth(2)?/callback");

        // 센터 홈페이지 공개 API — HomepagePublicApiProperties exact origins (/** 보다 먼저 등록)
        source.registerCorsConfiguration("/api/v1/public/tenants/**", createHomepagePublicTenantsCorsConfiguration());
        log.info("✅ 홈페이지 공개 tenants CORS 등록: /api/v1/public/tenants/**");

        source.registerCorsConfiguration("/**", configuration);
        log.info("✅ CORS 설정 완료: 모든 경로(/**)에 적용됨");
        
        return source;
    }

    /**
     * 센터 홈페이지 공개 tenants 경로 CORS.
     * <p>{@link HomepagePublicApiProperties#getAllowedOrigins()} exact origin 만 허용.
     * GET·POST·OPTIONS, credentials 비허용.</p>
     *
     * @return 경로 전용 CorsConfiguration
     */
    CorsConfiguration createHomepagePublicTenantsCorsConfiguration() {
        CorsConfiguration homepageCors = new CorsConfiguration();
        HomepagePublicApiProperties props = homepagePublicApiProperties != null
                ? homepagePublicApiProperties
                : new HomepagePublicApiProperties();
        List<String> origins = props.getAllowedOrigins() != null
                ? props.getAllowedOrigins()
                : List.of();
        homepageCors.setAllowedOrigins(new ArrayList<>(origins));
        homepageCors.setAllowedMethods(Arrays.asList("GET", "POST", "OPTIONS"));
        homepageCors.setAllowedHeaders(Arrays.asList(
                "Content-Type",
                "Accept",
                "Origin",
                "Access-Control-Request-Method",
                "Access-Control-Request-Headers",
                "Cache-Control"));
        homepageCors.setAllowCredentials(false);
        homepageCors.setMaxAge(300L);
        return homepageCors;
    }

    /**
     * 운영 CORS — {@link CorsConfiguration#checkOrigin(String)} 에서
     * {@link TenantHostSubdomainUtil#isNonProductionOrigin(String)} 비운영 Origin 을 거부한다.
     * {@code https://*.core-solution.co.kr} 패턴이 {@code *-dev}·{@code *.dev.core-solution.co.kr} 에도
     * 매칭되는 것을 막는다. e-trinity 등 다른 도메인은 util 이 false 를 반환하므로 기존 pattern 을 따른다.
     *
     * @return 운영용 CorsConfiguration
     */
    static CorsConfiguration createProductionCorsConfiguration() {
        return new CorsConfiguration() {
            @Override
            public String checkOrigin(String requestOrigin) {
                if (requestOrigin == null || requestOrigin.isBlank()) {
                    return null;
                }
                if (TenantHostSubdomainUtil.isNonProductionOrigin(requestOrigin)) {
                    return null;
                }
                return super.checkOrigin(requestOrigin);
            }
        };
    }

    /**
     * {@code tenant.host-aliases}(또는 {@code TENANT_HOST_ALIASES})에서 호스트를 읽어
     * CORS 허용 목록에 {@code https://}/{@code http://} exact origin 으로 합친다.
     * Spring 이 yml 기본값을 해석한 프로퍼티를 쓰므로 env 미설정·재시작 후에도 별칭이 반영된다.
     *
     * @param target 기존 허용 origin/pattern 목록 (변경됨)
     */
    private void mergeTenantHostAliasOriginsFromEnvironment(List<String> target) {
        String raw = environment.getProperty("tenant.host-aliases");
        if (raw == null || raw.isBlank()) {
            raw = environment.getProperty("TENANT_HOST_ALIASES");
        }
        Set<String> hosts = TenantHostSubdomainUtil.parseHostAliases(raw).keySet();
        int added = mergeTenantHostAliasOrigins(target, raw);
        log.info("🌐 CORS tenant.host-aliases 합류: added={}, hosts={}", added, hosts);
    }

    /**
     * {@code host:subdomain[,...]} 별칭 문자열의 hostname 을 CORS exact origin 으로 합친다.
     * 단위 테스트·패키지 내 재사용용. 시크릿이 아닌 hostname 만 다룬다.
     *
     * @param target 기존 허용 origin/pattern 목록 (변경됨)
     * @param rawAliases {@code TENANT_HOST_ALIASES} / {@code tenant.host-aliases} 원문
     * @return 새로 추가된 origin 개수
     */
    static int mergeTenantHostAliasOrigins(List<String> target, String rawAliases) {
        if (target == null) {
            return 0;
        }
        Map<String, String> aliases = TenantHostSubdomainUtil.parseHostAliases(rawAliases);
        if (aliases.isEmpty()) {
            return 0;
        }
        int added = 0;
        for (String host : aliases.keySet()) {
            if (host == null || host.isBlank()) {
                continue;
            }
            String httpsOrigin = "https://" + host;
            String httpOrigin = "http://" + host;
            if (!target.contains(httpsOrigin)) {
                target.add(httpsOrigin);
                added++;
            }
            if (!target.contains(httpOrigin)) {
                target.add(httpOrigin);
                added++;
            }
        }
        return added;
    }

    /**
     * {@code CORS_ALLOWED_ORIGINS}(쉼표 구분 exact origin)를 허용 목록에 합친다.
     * Spring Environment 우선, 없으면 프로세스 환경변수. 선택적 추가분이며
     * 별칭 CORS 의 SSOT 는 {@link #mergeTenantHostAliasOriginsFromEnvironment}.
     *
     * @param target 기존 허용 origin/pattern 목록 (변경됨)
     */
    private void mergeCorsAllowedOriginsFromEnv(List<String> target) {
        if (target == null) {
            return;
        }
        String raw = environment.getProperty("CORS_ALLOWED_ORIGINS");
        if (raw == null || raw.isBlank()) {
            raw = System.getenv("CORS_ALLOWED_ORIGINS");
        }
        if (raw == null || raw.isBlank()) {
            return;
        }
        for (String part : raw.split(",")) {
            if (part == null) {
                continue;
            }
            String origin = part.trim();
            if (origin.isEmpty() || target.contains(origin)) {
                continue;
            }
            target.add(origin);
        }
    }
    
    // 비밀번호 인코더는 PasswordPolicyConfig에서 관리
    
    /**
     * 인증 매니저 (기본 설정 사용)
     */
    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration authConfig) throws Exception {
        return authConfig.getAuthenticationManager();
    }
    
    
    
    // Rate Limiting 필터는 RateLimitingConfig에서 관리
    
    /**
     * 커스텀 인증 진입점
     */
    @Bean
    public CustomAuthenticationEntryPoint customAuthenticationEntryPoint() {
        return new CustomAuthenticationEntryPoint();
    }
    
    /**
     * 커스텀 접근 거부 핸들러.
     * 미인증 CSRF 실패 → EntryPoint(401) 위임을 위해 동일 EntryPoint 인스턴스를 주입한다.
     */
    @Bean
    public CustomAccessDeniedHandler customAccessDeniedHandler() {
        return new CustomAccessDeniedHandler(customAuthenticationEntryPoint());
    }
    
    /**
     * 세션 레지스트리
     */
    @Bean
    public org.springframework.security.core.session.SessionRegistry sessionRegistry() {
        return new org.springframework.security.core.session.SessionRegistryImpl();
    }

    /**
     * {@link HttpSessionTracker} 를 서블릿 컨테이너 HttpSessionListener 로 등록.
     *
     * @param httpSessionTracker 세션 인덱스 빈
     * @return 리스너 등록 빈
     */
    @Bean
    public org.springframework.boot.web.servlet.ServletListenerRegistrationBean<HttpSessionTracker>
            httpSessionTrackerListener(HttpSessionTracker httpSessionTracker) {
        return new org.springframework.boot.web.servlet.ServletListenerRegistrationBean<>(
            httpSessionTracker);
    }
    
    /**
     * 세션 인증 전략 (환경별 설정)
     */
    @Bean
    public SessionAuthenticationStrategy sessionAuthenticationStrategy() {
        ConcurrentSessionControlAuthenticationStrategy concurrentSessionControl = 
            new ConcurrentSessionControlAuthenticationStrategy(sessionRegistry());
        
        // 테넌트 중복로그인 허용과 충돌 방지 — Spring 상한은 CEILING(-1), 실효 정책은 Auth 계층
        concurrentSessionControl.setMaximumSessions(resolveMaxConcurrentSessions());
        concurrentSessionControl.setExceptionIfMaximumExceeded(false);
        
        RegisterSessionAuthenticationStrategy registerSession = 
            new RegisterSessionAuthenticationStrategy(sessionRegistry());
        
        return new CompositeSessionAuthenticationStrategy(
            Arrays.asList(concurrentSessionControl, registerSession)
        );
    }
    
    /**
     * CSRF 토큰 리포지토리
     */
    @Bean
    public CsrfTokenRepository csrfTokenRepository() {
        HttpSessionCsrfTokenRepository repository = new HttpSessionCsrfTokenRepository();
        repository.setHeaderName("X-XSRF-TOKEN");
        repository.setParameterName("_csrf");
        return repository;
    }
    
    /**
     * RestTemplate Bean (모든 프로파일에서 사용)
     */
    @Bean
    @Primary
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }
}
