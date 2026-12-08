package com.coresolution.consultation.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * {@link EntityNotFoundException} 한글 목적격 조사(을/를) 선택.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("EntityNotFoundException — 을/를 조사")
class EntityNotFoundExceptionParticleTest {

    @ParameterizedTest
    @CsvSource({
            "권한, 을",
            "역할, 을",
            "설정, 을",
            "사용자, 를",
            "대시보드, 를"
    })
    @DisplayName("objectParticle — 받침 유무")
    void objectParticle_byBatchim(String noun, String expected) {
        assertThat(EntityNotFoundException.objectParticle(noun)).isEqualTo(expected);
    }

    @Test
    @DisplayName("권한 → '권한을 찾을 수 없습니다'")
    void message_permission_usesEul() {
        EntityNotFoundException ex = new EntityNotFoundException("권한", 42L);
        assertThat(ex.getMessage()).startsWith("권한을 찾을 수 없습니다");
    }

    @Test
    @DisplayName("PG 설정 → 'PG 설정을 찾을 수 없습니다'")
    void message_pgConfig_usesEul() {
        EntityNotFoundException ex = new EntityNotFoundException("PG 설정", "cfg-1");
        assertThat(ex.getMessage()).startsWith("PG 설정을 찾을 수 없습니다");
    }

    @Test
    @DisplayName("역할 권한 → '역할 권한을 찾을 수 없습니다'")
    void message_rolePermission_usesEul() {
        EntityNotFoundException ex = new EntityNotFoundException("역할 권한", 99L);
        assertThat(ex.getMessage()).startsWith("역할 권한을 찾을 수 없습니다");
    }

    @Test
    @DisplayName("역할 → '역할을 찾을 수 없습니다'")
    void message_role_usesEul() {
        EntityNotFoundException ex = new EntityNotFoundException("역할", "role-1");
        assertThat(ex.getMessage()).startsWith("역할을 찾을 수 없습니다");
    }
}
