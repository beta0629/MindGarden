package com.coresolution.consultation.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 의도된 공개(비인증) 엔드포인트 마커.
 *
 * <p>Phase-1 권한 인벤토리 스캐너({@code EndpointPermissionDeclarationReportTest})가
 * {@code PUBLIC} 으로 분류한다. {@code SecurityConfig} 의 {@code permitAll} 과 별개이며,
 * 컨트롤러에 명시적으로 “공개 API” 임을 문서화·검증하기 위한 선언이다 마커다.</p>
 *
 * <p>클래스에 붙이면 해당 컨트롤러의 모든 핸들러에 적용되고, 메서드에 붙이면 해당 핸들러만
 * 공개로 본다. 권한 코드({@code hasPermission}) 마이그레이션 대상이 아니다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface PublicEndpoint {

    /**
     * 공개로 두는 사유(감사·리포트용). 비워 두어도 스캐너는 PUBLIC 으로 분류한다.
     *
     * @return 사유 문자열
     */
    String reason() default "";
}
