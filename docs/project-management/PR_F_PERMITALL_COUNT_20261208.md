# PR-F — SecurityConfig permitAll 집계 (prod / dev)

집계일: 2026-12-08  
기준 파일: `src/main/java/com/coresolution/consultation/config/SecurityConfig.java`

## 집계 방법

- prod 분기(`isProductionEnvironment() == true`)와 else(dev) 각각의
  `.authorizeHttpRequests(...)` 블록에서 **`.permitAll()` 호출 횟수**를 센다.
- 한 `requestMatchers(...).permitAll()` = 1회. 인자 개수와 무관.
- `.authenticated()` / `.hasAuthority()` / `.denyAll()` 은 제외.

## 결과

| 프로파일 | `.permitAll()` 횟수 |
|----------|---------------------|
| prod     | **30** |
| dev      | **30** |

#2016(비관리자 authz·CSRF·SMS) 대비 **증감 0**.

## 30 vs 40 갈림 사유 (파서)

일부 정적 파서가 **40**으로 세는 경우의 흔한 원인:

1. **매처 인자(경로 문자열) 개수**를 세거나, 한 줄의여러 path를 각각 카운트한다.
2. prod/dev **양쪽 블록을 합산**(30+10 중복 인식)하거나 주석·문서의 예시 경로를 포함한다.
3. CSRF `csrfIgnoredRequestMatchers()` 면제 목록을 permitAll 과 혼동한다(별개).

본 PR-F 기준 SSOT는 **블록별 `.permitAll()` 호출 30회(prod=dev)** 이다.
