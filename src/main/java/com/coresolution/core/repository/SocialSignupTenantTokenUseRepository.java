package com.coresolution.core.repository;

import com.coresolution.core.domain.social.SocialSignupTenantTokenUse;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * 소셜 가입 토큰 사용 기록 저장소.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Repository
public interface SocialSignupTenantTokenUseRepository extends JpaRepository<SocialSignupTenantTokenUse, String> {

    @Modifying
    @Query("DELETE FROM SocialSignupTenantTokenUse u WHERE u.expiresAt < :now")
    int deleteExpired(@Param("now") LocalDateTime now);
}
