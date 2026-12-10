package com.coresolution.consultation.exception;

/**
 * 엔티티를 찾을 수 없을 때 발생하는 예외
 * 개발 가이드 문서에 명시된 예외 처리 가이드라인 준수
 */
public class EntityNotFoundException extends RuntimeException {
    
    private final String entityName;
    private final Object identifier;
    
    public EntityNotFoundException(String message) {
        super(message);
        this.entityName = null;
        this.identifier = null;
    }
    
    public EntityNotFoundException(String entityName, Object identifier) {
        super(String.format("%s%s 찾을 수 없습니다. ID: %s",
                entityName, objectParticle(entityName), identifier));
        this.entityName = entityName;
        this.identifier = identifier;
    }
    
    public EntityNotFoundException(String entityName, Object identifier, String message) {
        super(message);
        this.entityName = entityName;
        this.identifier = identifier;
    }
    
    public EntityNotFoundException(String message, Throwable cause) {
        super(message, cause);
        this.entityName = null;
        this.identifier = null;
    }
    
    public EntityNotFoundException(String entityName, Object identifier, Throwable cause) {
        super(String.format("%s%s 찾을 수 없습니다. ID: %s",
                entityName, objectParticle(entityName), identifier), cause);
        this.entityName = entityName;
        this.identifier = identifier;
    }
    
    public String getEntityName() {
        return entityName;
    }
    
    public Object getIdentifier() {
        return identifier;
    }

    /**
     * 한글 목적격 조사(을/를) — 마지막 음절 받침 유무로 선택.
     *
     * <p>예: {@code 권한} → {@code 을}, {@code PG 설정} → {@code 을}, {@code 역할} → {@code 을},
     * {@code 사용자} → {@code 를}.</p>
     *
     * @param noun 명사 (null/빈문자면 {@code 를})
     * @return {@code 을} 또는 {@code 를}
     */
    static String objectParticle(String noun) {
        if (noun == null || noun.isEmpty()) {
            return "를";
        }
        char last = noun.charAt(noun.length() - 1);
        if (last < 0xAC00 || last > 0xD7A3) {
            return "를";
        }
        return ((last - 0xAC00) % 28 == 0) ? "를" : "을";
    }
}
