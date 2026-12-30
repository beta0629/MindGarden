-- =============================================================================
-- session_pass_procedure_parity.sh 전용 fixture. 임시 MySQL 의 빈 스키마에서만 실행한다.
-- 프로시저가 읽고 쓰는 컬럼만 둔다. 월 정액 컬럼은 이 파일 다음에 V20261229_001 이 추가하고,
-- 데이터는 그 뒤 LoadParityFixture() 로 넣는다.
-- =============================================================================

CREATE TABLE consultant_client_mappings (
    id BIGINT PRIMARY KEY,
    tenant_id VARCHAR(100) NOT NULL,
    consultant_id BIGINT NOT NULL,
    client_id BIGINT NOT NULL,
    total_sessions INT,
    used_sessions INT,
    remaining_sessions INT,
    status VARCHAR(32) NOT NULL,
    termination_reason TEXT,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at DATETIME,
    updated_by VARCHAR(100)
);

CREATE TABLE schedules (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id VARCHAR(100) NOT NULL,
    consultant_id BIGINT,
    client_id BIGINT,
    mapping_id BIGINT,
    status VARCHAR(32) NOT NULL,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE
);

-- expected_* 가 NULL 이 아니면 변경 후 프로시저의 결과가 그 값이어야 한다.
-- parity = TRUE 이면 변경 전·후 결과가 완전히 같아야 한다.
CREATE TABLE parity_case (
    mapping_id BIGINT PRIMARY KEY,
    scenario VARCHAR(10) NOT NULL,
    description VARCHAR(200) NOT NULL,
    parity BOOLEAN NOT NULL,
    expected_used INT,
    expected_remaining INT
);

CREATE TABLE parity_validation (
    phase VARCHAR(20) NOT NULL,
    mapping_id BIGINT NOT NULL,
    success BOOLEAN,
    message TEXT,
    results JSON,
    PRIMARY KEY (phase, mapping_id)
);

CREATE TABLE parity_sync (
    phase VARCHAR(20) PRIMARY KEY,
    success BOOLEAN,
    message TEXT,
    results JSON
);

CREATE TABLE parity_snapshot (
    phase VARCHAR(20) NOT NULL,
    mapping_id BIGINT NOT NULL,
    used_sessions INT,
    remaining_sessions INT,
    expired_sessions INT,
    status VARCHAR(32),
    updated_by VARCHAR(100),
    PRIMARY KEY (phase, mapping_id)
);

DELIMITER $$

CREATE PROCEDURE AddSchedules(
    IN p_consultant BIGINT, IN p_client BIGINT, IN p_mapping BIGINT, IN p_status VARCHAR(32), IN p_count INT)
BEGIN
    WHILE p_count > 0 DO
        INSERT INTO schedules (tenant_id, consultant_id, client_id, mapping_id, status)
        VALUES ('t1', p_consultant, p_client, p_mapping, p_status);
        SET p_count = p_count - 1;
    END WHILE;
END$$

CREATE PROCEDURE LoadParityFixture()
BEGIN
    INSERT INTO consultant_client_mappings
        (id, tenant_id, consultant_id, client_id, total_sessions, used_sessions, remaining_sessions,
         status, usage_type, expired_sessions, termination_reason)
    VALUES
        (11, 't1', 1, 101, 10, 3, 7, 'ACTIVE', NULL, NULL, NULL),
        (12, 't1', 1, 101, 5, 2, 3, 'COMPLETED', 'SESSION_PASS', NULL, NULL),
        (13, 't1', 1, 101, 8, 5, 3, 'ACTIVE', NULL, NULL, NULL),
        (21, 't1', 2, 102, 10, 1, 9, 'ACTIVE', NULL, NULL, NULL),
        (31, 't1', 3, 103, 2, 2, 0, 'ACTIVE', NULL, NULL, NULL),
        (32, 't1', 3, 104, 1, 0, 1, 'ACTIVE', NULL, NULL, NULL),
        (41, 't1', 4, 105, 10, 0, 10, 'ACTIVE', NULL, NULL, NULL),
        (42, 't1', 4, 105, 4, 0, 4, 'ACTIVE', 'MONTHLY_SUBSCRIPTION', NULL, NULL),
        (43, 't1', 4, 106, 2, 0, 2, 'ACTIVE', NULL, NULL, NULL),
        (44, 't1', 4, 106, 4, 1, 0, 'TERMINATED', 'MONTHLY_SUBSCRIPTION', 3, 'MONTHLY_PERIOD_EXPIRED'),
        (51, 't1', 5, 107, 4, 0, 4, 'ACTIVE', 'MONTHLY_SUBSCRIPTION', NULL, NULL),
        (52, 't1', 5, 107, 5, 0, 5, 'ACTIVE', 'MONTHLY_SUBSCRIPTION', NULL, NULL),
        (53, 't1', 5, 108, 4, 1, 0, 'TERMINATED', 'MONTHLY_SUBSCRIPTION', 3, 'MONTHLY_PERIOD_EXPIRED'),
        (54, 't1', 5, 109, 4, 0, 3, 'ACTIVE', 'MONTHLY_SUBSCRIPTION', 1, NULL),
        (55, 't1', 5, 110, 4, 1, 1, 'ACTIVE', 'MONTHLY_SUBSCRIPTION', 2, NULL),
        (61, 't1', 6, 111, 10, 0, 10, 'ACTIVE', NULL, NULL, NULL),
        (62, 't1', 6, 112, 10, 0, 10, 'ACTIVE', NULL, 3, NULL);

    INSERT INTO parity_case VALUES
        (11, '1', '회기권 3개 중 1 (일정 mapping_id 가 서로 다름)', TRUE, 5, 5),
        (12, '1', '회기권 3개 중 2 (COMPLETED, SESSION_PASS 명시)', TRUE, 5, 0),
        (13, '1', '회기권 3개 중 3 (쌍 전체 집계로 이미 유효)', TRUE, 5, 3),
        (21, '2', 'mapping_id NULL 일정 3 + 묶인 일정 1', TRUE, 4, 6),
        (31, '3', 'used > total 인데 used 만 어긋남', TRUE, 5, -3),
        (32, '3', 'used > total (mapping_id NULL 일정만)', TRUE, 3, -2),
        (41, '4', '월 정액과 공존하는 회기권 (월 정액 일정 제외)', FALSE, 4, 6),
        (42, '4', '회기권과 공존하는 월 정액', FALSE, 3, 1),
        (43, '4', '소멸 완료 월 정액과 공존하는 회기권 (remaining 음수)', FALSE, 3, -1),
        (44, '4', '공존 중 소멸 완료 월 정액 (덮어쓰기 금지)', FALSE, 1, 0),
        (51, '5', '월 정액 이번 기간 (매핑 단위)', FALSE, 4, 0),
        (52, '5', '월 정액 다음 기간 (매핑 단위)', FALSE, 1, 4),
        (53, '5', '소멸 완료 월 정액 (덮어쓰기 금지)', FALSE, 1, 0),
        (54, '5', '소멸 회기가 있는 ACTIVE 월 정액 보정', FALSE, 2, 1),
        (55, '5', '소멸 포함 불변식이 맞는 ACTIVE 월 정액 (무변경)', FALSE, 1, 1),
        (61, '6', '제외 상태·삭제·타 테넌트 일정은 세지 않음', TRUE, 2, 8),
        (62, '6', '회기권에 expired_sessions 가 있어도 무시', TRUE, 2, 8);

    CALL AddSchedules(1, 101, 11, 'COMPLETED', 2);
    CALL AddSchedules(1, 101, 11, 'BOOKED', 1);
    CALL AddSchedules(1, 101, 12, 'COMPLETED', 1);
    CALL AddSchedules(1, 101, 13, 'BOOKED', 1);

    CALL AddSchedules(2, 102, NULL, 'COMPLETED', 2);
    CALL AddSchedules(2, 102, NULL, 'BOOKED', 1);
    CALL AddSchedules(2, 102, 21, 'BOOKED', 1);

    CALL AddSchedules(3, 103, 31, 'COMPLETED', 4);
    CALL AddSchedules(3, 103, 31, 'BOOKED', 1);
    CALL AddSchedules(3, 104, NULL, 'COMPLETED', 3);

    CALL AddSchedules(4, 105, 41, 'COMPLETED', 3);
    CALL AddSchedules(4, 105, NULL, 'BOOKED', 1);
    CALL AddSchedules(4, 105, 42, 'COMPLETED', 1);
    CALL AddSchedules(4, 105, 42, 'BOOKED', 1);
    CALL AddSchedules(4, 105, 42, 'CONFIRMED', 1);
    CALL AddSchedules(4, 106, 43, 'COMPLETED', 3);
    CALL AddSchedules(4, 106, 44, 'COMPLETED', 2);

    CALL AddSchedules(5, 107, 51, 'COMPLETED', 1);
    CALL AddSchedules(5, 107, 51, 'BOOKED', 1);
    CALL AddSchedules(5, 107, 51, 'CONFIRMED', 1);
    CALL AddSchedules(5, 107, 51, 'IN_PROGRESS', 1);
    CALL AddSchedules(5, 107, 52, 'BOOKED', 1);
    CALL AddSchedules(5, 108, 53, 'COMPLETED', 2);
    CALL AddSchedules(5, 109, 54, 'COMPLETED', 2);
    CALL AddSchedules(5, 110, 55, 'COMPLETED', 1);

    CALL AddSchedules(6, 111, 61, 'COMPLETED', 2);
    CALL AddSchedules(6, 111, 61, 'CONFIRMED', 1);
    CALL AddSchedules(6, 111, 61, 'IN_PROGRESS', 1);
    CALL AddSchedules(6, 111, 61, 'CANCELLED', 1);
    INSERT INTO schedules (tenant_id, consultant_id, client_id, mapping_id, status, is_deleted)
    VALUES ('t1', 6, 111, 61, 'COMPLETED', TRUE), ('t2', 6, 111, 61, 'COMPLETED', FALSE);
    CALL AddSchedules(6, 112, 62, 'BOOKED', 2);

    -- 월 정액이 없는 쌍 400개. CRC32 로 만들어 실행할 때마다 같은 데이터가 나온다.
    INSERT INTO consultant_client_mappings
        (id, tenant_id, consultant_id, client_id, total_sessions, used_sessions, remaining_sessions,
         status, usage_type, is_deleted)
    WITH RECURSIVE pairs AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM pairs WHERE n < 400),
                   slots AS (SELECT 1 AS k UNION ALL SELECT 2 UNION ALL SELECT 3)
    SELECT 10000 + n * 10 + k, 't1', 1000 + n % 20, 2000 + n,
           1 + CRC32(CONCAT('total', n, k)) % 12,
           CRC32(CONCAT('used', n, k)) % 8,
           CAST(CRC32(CONCAT('remaining', n, k)) % 14 AS SIGNED) - 3,
           ELT(1 + CRC32(CONCAT('status', n, k)) % 6,
               'ACTIVE', 'ACTIVE', 'ACTIVE', 'COMPLETED', 'TERMINATED', 'PENDING_PAYMENT'),
           IF(CRC32(CONCAT('type', n, k)) % 2 = 0, NULL, 'SESSION_PASS'),
           CRC32(CONCAT('deleted', n, k)) % 15 = 0
    FROM pairs CROSS JOIN slots
    WHERE k <= 1 + CRC32(CONCAT('slots', n)) % 3;

    INSERT INTO parity_case
    SELECT id, '랜덤', '월 정액이 없는 쌍', TRUE, NULL, NULL
    FROM consultant_client_mappings WHERE id > 10000;

    -- mapping_id: NULL / 같은 쌍의 매핑 / 다른 쌍의 회기권 / 없는 매핑
    INSERT INTO schedules (tenant_id, consultant_id, client_id, mapping_id, status, is_deleted)
    WITH RECURSIVE pairs AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM pairs WHERE n < 400),
                   items AS (SELECT 1 AS s UNION ALL SELECT s + 1 FROM items WHERE s < 14)
    SELECT IF(CRC32(CONCAT('tenant', n, '-', s)) % 12 = 0, 't2', 't1'), 1000 + n % 20, 2000 + n,
           CASE CRC32(CONCAT('link', n, '-', s)) % 6
               WHEN 0 THEN NULL
               WHEN 1 THEN 10000 + (1 + n % 400) * 10 + 1
               WHEN 2 THEN 999999
               ELSE 10000 + n * 10 + 1 + CRC32(CONCAT('slot', n, '-', s)) % 3
           END,
           ELT(1 + CRC32(CONCAT('st', n, '-', s)) % 7,
               'COMPLETED', 'COMPLETED', 'BOOKED', 'BOOKED', 'CONFIRMED', 'IN_PROGRESS', 'CANCELLED'),
           CRC32(CONCAT('sdel', n, '-', s)) % 10 = 0
    FROM pairs CROSS JOIN items
    WHERE s <= CRC32(CONCAT('items', n)) % 15;
END$$

CREATE PROCEDURE CaptureValidation(IN p_phase VARCHAR(20))
BEGIN
    DECLARE done INT DEFAULT FALSE;
    DECLARE v_id BIGINT;
    DECLARE v_success BOOLEAN;
    DECLARE v_message TEXT;
    DECLARE v_results JSON;
    DECLARE ids CURSOR FOR SELECT mapping_id FROM parity_case ORDER BY mapping_id;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = TRUE;
    OPEN ids;
    each_id: LOOP
        FETCH ids INTO v_id;
        IF done THEN
            LEAVE each_id;
        END IF;
        CALL ValidateMappingIntegrity(v_id, 't1', v_success, v_message, v_results);
        INSERT INTO parity_validation VALUES (p_phase, v_id, v_success, v_message, v_results);
    END LOOP;
    CLOSE ids;
END$$

CREATE PROCEDURE CaptureSnapshot(IN p_phase VARCHAR(20))
BEGIN
    INSERT INTO parity_snapshot
    SELECT p_phase, id, used_sessions, remaining_sessions, expired_sessions, status, updated_by
    FROM consultant_client_mappings;
END$$

-- 검증 → 동기화 → 검증 → 동기화(재실행) 순서로 실행하고 단계별 결과를 남긴다.
CREATE PROCEDURE RunParity()
BEGIN
    DECLARE v_success BOOLEAN;
    DECLARE v_message TEXT;
    DECLARE v_results JSON;
    CALL CaptureSnapshot('initial');
    CALL CaptureValidation('initial');
    CALL SyncAllMappings('t1', 'parity-run-1', v_success, v_message, v_results);
    INSERT INTO parity_sync VALUES ('sync1', v_success, v_message, JSON_REMOVE(v_results, '$.sync_timestamp'));
    CALL CaptureSnapshot('sync1');
    CALL CaptureValidation('sync1');
    CALL SyncAllMappings('t1', 'parity-run-2', v_success, v_message, v_results);
    INSERT INTO parity_sync VALUES ('sync2', v_success, v_message, JSON_REMOVE(v_results, '$.sync_timestamp'));
    CALL CaptureSnapshot('sync2');
END$$

DELIMITER ;
