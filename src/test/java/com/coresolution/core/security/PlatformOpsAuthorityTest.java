package com.coresolution.core.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.coresolution.core.constants.SecurityRoleConstants;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * {@link PlatformOpsAuthority} — OpsPermissionUtils ROLE_OPS 위임 단위 테스트.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("PlatformOpsAuthority")
class PlatformOpsAuthorityTest {

    private final PlatformOpsAuthority platformOps = new PlatformOpsAuthority();

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("ROLE_OPS → check/hasOps true")
    void ops_true() {
        setAuthentication(SecurityRoleConstants.ROLE_OPS);
        assertThat(platformOps.check()).isTrue();
        assertThat(platformOps.hasOps()).isTrue();
    }

    @Test
    @DisplayName("ROLE_ADMIN 만 → false (isAdmin 미사용)")
    void adminOnly_false() {
        setAuthentication(SecurityRoleConstants.ROLE_ADMIN);
        assertThat(platformOps.check()).isFalse();
        assertThat(platformOps.hasOps()).isFalse();
    }

    private static void setAuthentication(String authority) {
        Authentication authentication = new UsernamePasswordAuthenticationToken(
                "principal",
                "n/a",
                List.of(new SimpleGrantedAuthority(authority)));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
