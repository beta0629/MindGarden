package com.coresolution.consultation.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.coresolution.core.domain.social.SocialSignupTenantTokenUse;
import com.coresolution.core.repository.SocialSignupTenantTokenUseRepository;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * 소셜 가입 토큰 1회용 기록 — jti PK 중복 거부, 만료 정리.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@Transactional
@ActiveProfiles("test")
@DisplayName("SocialSignupTenantTokenUseRepository")
class SocialSignupTenantTokenUseRepositoryTest {

    @Autowired
    private SocialSignupTenantTokenUseRepository repository;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    private static SocialSignupTenantTokenUse use(String jti, LocalDateTime expiresAt) {
        SocialSignupTenantTokenUse u = new SocialSignupTenantTokenUse();
        u.setJti(jti);
        u.setExpiresAt(expiresAt);
        u.setUsedAt(LocalDateTime.now(ZoneOffset.UTC));
        return u;
    }

    @Test
    @DisplayName("같은 jti 두 번째 저장은 PK 충돌로 거부된다")
    void duplicateJtiRejected() {
        String jti = UUID.randomUUID().toString();
        LocalDateTime exp = LocalDateTime.now(ZoneOffset.UTC).plusSeconds(960);
        repository.saveAndFlush(use(jti, exp));

        entityManager.clear(); // 다른 인스턴스·세션처럼 1차 캐시에 없는 상태에서 재삽입
        SocialSignupTenantTokenUse second = use(jti, exp);
        assertThatThrownBy(() -> {
            entityManager.persist(second);
            entityManager.flush();
        }).isInstanceOfAny(org.hibernate.exception.ConstraintViolationException.class,
                DataIntegrityViolationException.class, jakarta.persistence.PersistenceException.class);
    }

    @Test
    @DisplayName("만료된 기록만 정리된다")
    void expiredRowsCleaned() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        String expired = UUID.randomUUID().toString();
        String live = UUID.randomUUID().toString();
        repository.saveAndFlush(use(expired, now.minusSeconds(1)));
        repository.saveAndFlush(use(live, now.plusSeconds(900)));

        repository.deleteExpired(now);
        repository.flush();

        assertThat(repository.existsById(expired)).isFalse();
        assertThat(repository.existsById(live)).isTrue();
    }
}
