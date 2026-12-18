package com.coresolution.consultation.service;

import com.coresolution.core.domain.social.SocialSignupTenantTokenUse;
import com.coresolution.core.repository.SocialSignupTenantTokenUseRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 소셜 가입 서명 토큰 1회용 소비. DB PK(jti) 로 다중 인스턴스에서도 두 번째 사용을 거부한다.
 *
 * <p>소비는 별도 트랜잭션(REQUIRES_NEW)으로 즉시 커밋한다 — 이후 가입이 실패해도 토큰은 다시 쓸 수 없다
 * (앱은 social-login 부터 다시 시도한다).</p>
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SocialSignupTenantTokenUseService {

    private final SocialSignupTenantTokenUseRepository repository;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    /**
     * jti 를 사용 처리한다. 만료된 기록은 먼저 정리한다.
     *
     * @param jti            토큰 1회용 식별자
     * @param expiresAtEpoch 토큰 만료 시각(초)
     * @return 처음 사용이면 true, 이미 사용됐으면 false
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean consume(String jti, long expiresAtEpoch) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        repository.deleteExpired(now);
        // save() 는 할당 ID 를 merge(덮어쓰기)하므로 반드시 persist 로 삽입해 PK 충돌을 일으킨다.
        SocialSignupTenantTokenUse use = new SocialSignupTenantTokenUse();
        use.setJti(jti);
        use.setExpiresAt(LocalDateTime.ofInstant(Instant.ofEpochSecond(expiresAtEpoch), ZoneOffset.UTC));
        use.setUsedAt(now);
        try {
            entityManager.persist(use);
            entityManager.flush();
            return true;
        } catch (org.springframework.dao.DataAccessException | jakarta.persistence.PersistenceException e) {
            // 동시 요청이 먼저 삽입한 경우
            return false;
        }
    }
}
