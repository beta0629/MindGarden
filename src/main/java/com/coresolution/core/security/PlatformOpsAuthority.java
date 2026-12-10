package com.coresolution.core.security;

import com.coresolution.core.util.OpsPermissionUtils;
import org.springframework.stereotype.Component;

/**
 * 플랫폼 OPS({@code ROLE_OPS}) SpEL 빈 — 온보딩 {@link OpsPermissionUtils#requireOps()} 와 동일 판정.
 *
 * <p>사용 예: {@code @PreAuthorize("@platformOps.check()")} /
 * {@code @PreAuthorize("@platformOps.hasOps()")}.
 * {@link com.coresolution.consultation.util.AdminRoleUtils#isAdmin} 를 쓰지 않는다.</p>
 *
 * <p>OPS 보유자 배정 SSOT: Ops Portal 로그인 env
 * ({@code ops.admin.userId}/{@code OPS_ADMIN_USERNAME},
 * {@code OPS_ADMIN_PASSWORD}, {@code OPS_ADMIN_ROLE}).
 * 비밀번호 공란 시 로그인 fail-closed. Flyway 로 ROLE_OPS 시드하지 않는다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@Component("platformOps")
public class PlatformOpsAuthority {

    /**
     * 현재 인증이 플랫폼 OPS 인지 여부.
     *
     * @return {@link OpsPermissionUtils#hasOpsAuthority()} 결과
     */
    public boolean check() {
        return OpsPermissionUtils.hasOpsAuthority();
    }

    /**
     * {@link #check()} 별칭 — SpEL {@code @platformOps.hasOps()}.
     *
     * @return {@link #check()} 와 동일
     */
    public boolean hasOps() {
        return check();
    }
}
