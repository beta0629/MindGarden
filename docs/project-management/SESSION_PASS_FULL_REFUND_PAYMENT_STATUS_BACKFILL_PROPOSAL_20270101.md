# 회기권 전액(잔여 전량) 환불 — paymentStatus 보정 방안 제안서

**작성일**: 2027-01-01  
**기준 브랜치/변경**: `partialRefundMapping` 회기권 잔여 0 → `CANCELLED` + `REFUNDED` write-path 정렬 이후  
**범위**: 문서만. **실제 배치·Flyway·수동 SQL은 본 문서에 포함하지 않으며 실행하지 않는다.**

---

## 1. 배경

회기권 잔여를 `POST .../partial-refund`로 전부 환불하면 과거 write-path는 `SESSIONS_EXHAUSTED`만 두고 `paymentStatus`를 `APPROVED`로 남겼다.  
월 정액은 같은 API에서 `CANCELLED` + `REFUNDED`로 맞춘다. 그 결과:

- `MappingRefundedAmountReader` / 결제 이력 KPI / 대시보드 `completedPayments`(APPROVED 건수) / 특별지원 급여 게이트가 회기권 전액 환불을 “아직 승인된 결제”로 볼 수 있다.
- Side Peek 상태-only 종료를 이어서 탄 경우 `TERMINATED` + `APPROVED` + 환불 EXPENSE가 함께 남을 수 있다.

신규 write-path는 잔여 전량 부분 환불을 월 정액과 같이 `CANCELLED` + `REFUNDED`로 맞춘다. **이미 쌓인 행만** 별도 보정 대상이다.

---

## 2. 보정 대상 조건 (AND)

앱이 테넌트 컨텍스트에서 조회할 때 다음을 **모두** 만족하는 `consultant_client_mappings` 행:

1. 회기권: `usage_type`이 `SESSION_PASS`이거나 null(레거시 회기권)이며 월 정액(`MONTHLY_SUBSCRIPTION`)이 아님  
2. `status` ∈ {`SESSIONS_EXHAUSTED`, `TERMINATED`}  
3. `payment_status` = `APPROVED`  
4. 동일 `tenant_id`·매핑 관련 `financial_transactions` 중 **활성** 부분환불 EXPENSE(`CONSULTATION_PARTIAL_REFUND` 계열, CANCELLED/REJECTED/삭제 제외) **합계 = 해당 매핑 결제액**(`payment_amount` 우선, 없으면 `package_price`)

제외 예:

- 자연 회기 소진만 있고 환불 EXPENSE가 없거나 합계 &lt; 결제액인 행  
- 이미 `payment_status=REFUNDED`인 행  
- Path B 쇼핑 주문 전액 환불로 clinic이 따로 관리되는 행(별도 정책)

---

## 3. Flyway vs 앱 수준 배치 — 권장

| 방식 | 평가 |
|------|------|
| **Flyway 데이터 UPDATE** | **비권장.** 테넌트·금액 조건이 운영 데이터 의존이고, 특별지원 지급 이력과 충돌할 수 있으며, 롤백이 스키마 마이그레이션과 섞인다. 프로젝트 원칙상 “판단이 필요한 데이터 보정은 Flyway 금지”에 가깝다. |
| **앱 수준 배치(권장)** | Admin/ops 전용 서비스 + dry-run/apply 플래그. `TenantContextHolder`로 **테넌트별** 실행, 대상 ID·건수만 로그, apply 시 행 잠금 후 `CANCELLED`+`REFUNDED`(+ `termination_reason`/`terminated_at` 정렬)만 갱신. ERP 전표는 **다시 만들지 않음**. |

권장: **앱 배치**. Flyway는 스키마/프로시저용으로 두고 본 보정에는 쓰지 않는다.

---

## 4. 드라이런

필수. apply 전에:

- 테넌트 ID(필수), 선택적 mapping ID 필터  
- 출력: 대상 **건수**, **mapping id 목록**, status/paymentStatus 현재값, 부분환불 EXPENSE 합계, 결제액  
- DB UPDATE / 전표 INSERT 없음  
- 결과는 운영 승인 티켓에 첨부

구현 시 하드코딩 금지(테넌트·금액 리터럴을 소스에 박지 않음). 파라미터·설정으로만 받는다.

---

## 5. 테넌트별 실행

1. 테넌트 A dry-run → 승인 → apply  
2. 테넌트 B … 순차  
3. 한 번에 전 테넌트 일괄 apply 금지(장애·특별지원 영향 범위 통제)

멀티테넌트: 배치 진입 시 `tenantId` 필수, Repository는 `findByTenantId…`만 사용.

---

## 6. 되돌리기

- apply 전: 대상 행의 `id`, `status`, `payment_status`, `termination_reason`, `terminated_at`, `end_date` 스냅샷을 배치 감사 테이블 또는 승인 첨부 JSON으로 보관  
- 되돌리기: **동일 앱 배치의 reverse 모드**로 스냅샷 복원. 전표·스케줄은 건드리지 않음  
- “다시 SESSIONS_EXHAUSTED로”만 일괄 되돌리는 Blind UPDATE는 금지(자연 소진과 환불 소진이 섞임)

---

## 7. 특별지원 급여가 이미 지급된 경우

특별지원 SP는 `payment_status IN ('CONFIRMED','PAY','DEP','APPROVED')`일 때 지급 후보로 본다(`REFUNDED` 제외).  
이미 `special_support_monthly_payouts`에 지급된 매핑을 `REFUNDED`로만 바꾸면:

- **과거 지급 행은 자동 취소되지 않음**(추측 아님: recalc SP는 특별지원을 재삽입하지 않음)  
- 이후 월 계산에서는 동일 매핑이 후보에서 빠짐  

주의:

1. dry-run에 “해당 매핑이 특별지원 지급 이력에 있는지” 플래그를 포함  
2. 지급 이력이 있으면 **자동 apply 대상에서 제외**하거나, 급여/회계 승인 후에만 수동 큐로 이동  
3. 지급 취소를 배치가 수행하지 말 것 — 급여 도메인 별도 절차

---

## 8. apply 시 권장 필드 정렬 (참고)

전표·금액 재계산 없이 플래그만:

- `status` → `CANCELLED` (`TERMINATED`였던 환불 완료 행 포함; 이관·병합 TERMINATED는 대상 조건 4번에서 제외되어야 함)  
- `payment_status` → `REFUNDED`  
- `termination_reason` → `PARTIAL_REFUND_EXHAUSTED` (신규 write-path와 동일)  
- `terminated_at` / `end_date` 비어 있으면 보정 시각으로 채움  

ERP EXPENSE/INCOME은 유지(이미 순액 반영된 전제).

---

## 9. 완료 정의 (보정 배치 구현 시)

- [ ] dry-run이 테넌트별 건수·ID만 출력하고 쓰기를 하지 않음  
- [ ] apply가 대상 조건 4항을 재검증한 뒤에만 UPDATE  
- [ ] 특별지원 지급 이력 있는 행은 기본 스킵 + 리포트  
- [ ] reverse 모드로 스냅샷 복원 가능  
- [ ] 회귀: 신규 write-path IT(회기권 전액 → CANCELLED+REFUNDED, 일부 → APPROVED) 유지  
