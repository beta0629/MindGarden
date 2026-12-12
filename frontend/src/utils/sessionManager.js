import { API_BASE_URL, AUTH_API } from '../constants/api';
import {
  SESSION_CHECK_INTERVAL,
  SESSION_CHECK_TIMEOUT,
  SESSION_CHECK_CALLER_CAP_MS,
  SESSION_CHECK_COOLDOWN_MS,
  SESSION_TERMINATED_DUPLICATE_ERROR_CODE,
  DUPLICATE_LOGIN_REDIRECT_SEARCH,
  FETCH_INIT_SKIP_FORM_SESSION_HOOK,
  HTTP_AUTHORIZATION_HEADER,
  LOGOUT_REDIRECT_QUERY,
  SESSION_LOGOUT_REASON
} from '../constants/session';
import { LOGIN_RETURN_URL_PARAM } from '../constants/consultationLogAutosaveConstants';
import { getDefaultApiHeaders, getDefaultApiHeadersWithCsrf } from './apiHeaders';
import {
  buildTenantAuthBaseUrl,
  getTenantSubdomainFromHost,
  isLocalhost
} from './subdomainUtils';
import { isTransientNetworkError, notifyTransientNetworkIssue } from './networkErrorUtils';
import { getCurrentLocationReturnUrl, redirectToLoginPageOnce } from './sessionRedirect';
import { rememberLoginReturnPath, sanitizeLoginReturnPath } from './loginReturnPath';
import { clearStoredSessionExpiry, computeSessionExpiryState, syncStoredSessionExpiry } from './sessionExpiryDisplay';
import { clearJustRefreshed, hasStoredAccessToken, hasStoredRefreshToken, isWithinAuthGraceWindow } from './sessionAuthPolicy';
import { isBackground401KeepUser, loadSessionSecurityFlags } from './sessionSecurityFlags';
import { isPublicSpaPath } from './publicSpaPaths';
import { purgeAllLegacyConsultationLogLocalDrafts } from './consultationLogLocalDraft';
import { purgeAllDraftBackups, purgeRescueBackupsOfOtherUsers } from './consultationLogDraftBackupStore';

/** 로그아웃 직후 /login 마운트 게이트(sessionStorage). */
const POST_LOGOUT_GATE_KEY = 'mg_post_logout';
/**
 * 이번 로그아웃 사이클에서 서버 logout POST 가 이미 성공했음을 표시.
 * location.replace 이후 싱글톤이 재생성되어도 invalidate 가 두 번째 POST 를 내지 않게 한다.
 */
const LOGOUT_SERVER_OK_KEY = 'mg_logout_server_ok';

/**
 * 만료 로그아웃이 맡길 복귀 경로.
 * {@code returnPath} 를 넘기면 그 값만 검사한다(이미 /login 으로 바뀐 주소를 다시 읽지 않음).
 * 없으면 현재 주소. 안전하지 않으면 빈 문자열.
 *
 * @param {{ returnPath?: string }} [options]
 * @returns {string}
 */
function resolvePostLogoutReturnPath(options = {}) {
  const rawReturn = Object.prototype.hasOwnProperty.call(options, 'returnPath')
    ? options.returnPath
    : getCurrentLocationReturnUrl();
  return sanitizeLoginReturnPath(rawReturn);
}

/**
 * 로그아웃 후 /login 검색 문자열.
 * 기본은 {@code ?logout=success}. 세션 만료 보존 옵션일 때만 안전한 내부 경로를
 * {@code redirect} 로 붙인다(스킴·//·외부·/login 자기참조는 sanitize 가 거부).
 *
 * @param {{ preserveReturnPath?: boolean, reason?: string, returnPath?: string }} [options]
 * @returns {string} 선행 ? 포함
 */
export function buildPostLogoutLoginSearch(options = {}) {
  const params = new URLSearchParams();
  params.set(LOGOUT_REDIRECT_QUERY.PARAM, LOGOUT_REDIRECT_QUERY.SUCCESS);
  const preserveReturnPath = options.preserveReturnPath === true
    || options.reason === SESSION_LOGOUT_REASON.SESSION_EXPIRY;
  if (preserveReturnPath) {
    const safePath = resolvePostLogoutReturnPath(options);
    if (safePath) {
      params.set(LOGIN_RETURN_URL_PARAM, safePath);
    }
  }
  return `?${params.toString()}`;
}

/**
 * current-user / session-info 등: `{ success, data }` 래퍼면 `data`만 사용.
 * 평면이면 그대로 반환. 래퍼를 벗기지 못하면 타이밍 필드가 비어 idle 모달이 동작하지 않을 수 있음.
 *
 * @param {unknown} body
 * @returns {unknown}
 */
function unwrapApiResponseData(body) {
  if (body && typeof body === 'object' && 'success' in body && 'data' in body) {
    return body.data;
  }
  return body;
}

/**
 * current-user 401 본문이 중복 로그인 종료인지 판별.
 * @param {unknown} body
 * @returns {boolean}
 */
function isDuplicateLoginTerminatedResponse(body) {
  if (!body || typeof body !== 'object') {
    return false;
  }
  const code = body.errorCode
    || body.data?.errorCode
    || body.error;
  return code === SESSION_TERMINATED_DUPLICATE_ERROR_CODE;
}

/**
 * 클라이언트가 이미 만료로 보는 세션인지.
 * 서버는 비활성 user_sessions(타임아웃 포함)에도 중복 로그인 errorCode 를 붙인다.
 * 남은 시간이 0 이하이면 그 코드는 만료이지 중복 로그인이 아니다.
 *
 * @param {object|null|undefined} sessionInfo
 * @returns {boolean}
 */
function isLocalSessionExpired(sessionInfo) {
  if (!sessionInfo || typeof sessionInfo !== 'object') {
    return false;
  }
  const { remainingMs } = computeSessionExpiryState(sessionInfo, Date.now(), {
    allowFallback: false
  });
  return remainingMs != null && remainingMs <= 0;
}

/**
 * current-user / session-info 확인용 헤더.
 * idleExpiry 는 Authorization(Bearer) 를 제거해, 만료된 HttpSession 이 JWT 만으로 200 이 되며
 * lastAccessedTime 이 리셋되는 경로를 타지 않게 한다. 그 외 경로는 getDefaultApiHeaders() 그대로다.
 * refresh 재시도의 명시 Bearer 는 이 함수를 쓰지 않는다 (idleExpiry 401 은 그 전에 return).
 *
 * @param {boolean} idleExpiry
 * @returns {Record<string, string>}
 */
function buildSessionProbeHeaders(idleExpiry) {
  const headers = { ...getDefaultApiHeaders() };
  if (idleExpiry) {
    delete headers[HTTP_AUTHORIZATION_HEADER];
  }
  return headers;
}

/**
 * session-info 응답을 클라이언트 UI(잔여 리필)용으로 정규화.
 * session-info 200 = 방금 접근이므로 lastAccessed가 serverNow보다 오래되면 승격한다.
 *
 * @param {unknown} sessionData
 * @returns {unknown}
 */
function normalizeSessionInfoForClient(sessionData) {
  if (!sessionData || typeof sessionData !== 'object') {
    return sessionData;
  }
  const clientReceivedAt = Date.now();
  let serverNow = Number(sessionData.serverNow);
  if (!Number.isFinite(serverNow)) {
    serverNow = clientReceivedAt;
  }
  let lastAccessedTime = Number(sessionData.lastAccessedTime);
  if (!Number.isFinite(lastAccessedTime) || lastAccessedTime < serverNow) {
    lastAccessedTime = serverNow;
  }
  return {
    ...sessionData,
    serverNow,
    lastAccessedTime,
    clientReceivedAt
  };
}

/**
 * current-user 가 멈추거나 refresh 가 안 끝나도 호출자(로그인 버튼)를 상한 시간만 붙잡는다.
 * 진행 중 확인 자체는 그대로 두고, 이 promise 만 풀어 준다.
 *
 * @param {SessionManager} sessionManager
 * @param {Promise<boolean>} promise
 * @returns {Promise<boolean>}
 */
function awaitSessionCheckWithCap(sessionManager, promise) {
  let timer;
  const cap = new Promise((resolve) => {
    timer = setTimeout(() => {
      console.warn('세션 확인 호출 상한 초과 — 로그인 버튼을 더 기다리지 않음');
      // setUser 만으로 true 가 되면 OAuth requireServerVerify 팬텀 로그인 발생.
      // current-user 성공 시에만 본 promise 가 true 를 resolve 한다.
      resolve(false);
    }, SESSION_CHECK_CALLER_CAP_MS);
  });
  return Promise.race([promise, cap]).finally(() => {
    clearTimeout(timer);
  });
}

/** hung fetch가 inflightCheckPromise를 영구 차단하지 않도록 AbortSignal 생성 */
function createSessionCheckAbortSignal() {
  if (typeof AbortSignal !== 'undefined' && typeof AbortSignal.timeout === 'function') {
    return AbortSignal.timeout(SESSION_CHECK_TIMEOUT);
  }
  const controller = new AbortController();
  setTimeout(() => controller.abort(), SESSION_CHECK_TIMEOUT);
  return controller.signal;
}

class SessionManager {
  constructor() {
    this.user = null;
    this.sessionInfo = null;
    this.isLoading = false;
    this.listeners = [];
    this.lastCheckTime = 0;
    this.lastVerifiedAt = 0;
    this.checkInProgress = false;
    this.minCheckInterval = SESSION_CHECK_INTERVAL;
    this.isProfileEditing = false; // 프로필 수정 중 플래그
    this.isFormSubmitting = false; // 폼 제출 중 플래그
    this.formSubmitCount = 0; // 폼 제출 카운터
    // 동시 호출(force 포함) 중복 fetch 방지: 진행 중 promise 공유 (P0 hotfix 2026-06-12)
    this.inflightCheckPromise = null;
    // 서버 logout POST: in-flight 공유 + 사이클 내 성공 후 no-op (유휴/수동 이중 POST 방지)
    this._logoutInFlight = null;
    this._logoutCompletedOk = this._readPersistedLogoutServerOk();

    // localStorage에서 사용자 정보 복원
    this.restoreUserFromStorage();

    // 전역 폼 제출 감지 이벤트 리스너 등록
    this.setupGlobalFormListeners();
  }

  // localStorage에서 사용자 정보 복원
  restoreUserFromStorage() {
    try {
      const storedUser = localStorage.getItem('userInfo');
      if (storedUser) {
        this.user = JSON.parse(storedUser);
        console.log('✅ sessionManager 사용자 정보 복원:', { userId: this.user?.id });
      }
    } catch (error) {
      console.error('❌ 사용자 정보 복원 실패:', error);
      this.user = null;
    }
  }

  // 전역 폼 제출 감지 설정
  setupGlobalFormListeners() {
    if (typeof window !== 'undefined') {
      // 폼 제출 시작 감지
      document.addEventListener('submit', (e) => {
        // 폼이 실제로 제출되는 경우에만 감지
        if (e.target.tagName === 'FORM') {
          this.startFormSubmit();
        }
      });

      // fetch 요청 감지 (AJAX 폼 제출)
      const originalFetch = window.fetch;
      window.fetch = async(...args) => {
        const method = (args[1]?.method || args[0]?.method || 'GET').toUpperCase();
        const reqUrl = typeof args[0] === 'string' ? args[0] : (args[0]?.url || '');
        // 로그아웃·세션 무효화는 폼 훅에서 제외 — endFormSubmit → checkSession(true) 가
        // 서버 세션이 아직 남은 경우 current-user 로 사용자를 되살리는 부작용 방지.
        // refresh-token 은 세션 확인·401 재시도 내부에서 호출되므로 훅이 또 확인을 걸지 않게 제외.
        // 호출자가 401 을 직접 처리하는 요청(ajax throwOnUnauthorized)도 제외 — 훅의 세션 재확인이
        // 호출자보다 먼저 returnUrl 없이 /login 으로 보내 401 보관 백업·복귀 경로를 끊지 않게 한다.
        const skipFormSessionHook =
          args[1]?.[FETCH_INIT_SKIP_FORM_SESSION_HOOK] === true ||
          (typeof reqUrl === 'string' &&
            (reqUrl.includes('/api/v1/auth/logout') ||
              reqUrl.includes('/api/auth/logout') ||
              reqUrl.includes('/api/v1/auth/clear-session') ||
              reqUrl.includes('/api/auth/clear-session') ||
              reqUrl.includes(AUTH_API.REFRESH_TOKEN)));

        if (['POST', 'PUT', 'DELETE', 'PATCH'].includes(method) && !skipFormSessionHook) {
          this.startFormSubmit();
        }

        try {
          const result = await originalFetch(...args);
          return result;
        } finally {
          if (['POST', 'PUT', 'DELETE', 'PATCH'].includes(method) && !skipFormSessionHook) {
            this.endFormSubmit();
          }
        }
      };
    }
  }

  /**
   * 세션 상태 확인.
   *
   * @param {boolean} [force=false] 쿨다운·중복 방지 무시
   * @param {{ background?: boolean, idleExpiry?: boolean }} [options]
   *   background=true: 주기 폴·폼 훅·로그인 직후 확인. current-user 401 이어도
   *   사용자를 유지하고 /login 으로 보내지 않는다(중복 로그인 종료 401 만 예외).
   *   idleExpiry=true: 유휴 경고 모달 만료 재확인. grace·토큰 갱신·background 유지로
   *   세션을 되살리지 않는다. 리다이렉트는 모달 logout() → /login?logout=success.
   *   idleExpiry 재확인의 current-user·session-info 는 Bearer 를 보내지 않는다.
   * @returns {Promise<boolean>} 세션 유효 여부
   */
  async checkSession(force = false, options = {}) {
    const idleExpiry = options.idleExpiry === true;
    // 유휴 만료는 백그라운드 401 유지 대상이 아니다. background 플래그가 같이 와도 끈다.
    const background = idleExpiry ? false : options.background === true;
    const skipAuthGrace = options.skipAuthGrace === true;
    const now = Date.now();

    // /public/sct/ — current-user 호출 금지 (SessionContext boot skip 과 정합)
    if (typeof window !== 'undefined'
        && window.location.pathname
        && window.location.pathname.startsWith('/public/sct/')) {
      console.log('🔄 세션 체크 스킵 (공개 SCT SPA)');
      return this.user !== null;
    }

    // 프로필 수정 중이면 세션 체크 스킵
    if (this.isProfileEditing && !force) {
      console.log('🔄 세션 체크 스킵 (프로필 수정 중)');
      return this.user !== null;
    }

    // 강제 확인이 아니고, 이미 체크 중이거나 최근에 체크했으면 스킵
    // 3초 이내 최근 체크: 무조건 스킵 (무한루프 근본 방지)
    if (!force && this.lastCheckTime && (now - this.lastCheckTime) < SESSION_CHECK_COOLDOWN_MS) {
      return this.user !== null;
    }
    // 페이지 이동 시에는 더 긴 간격 적용
    const minInterval = this.isPageNavigation() ? this.minCheckInterval * 3 : this.minCheckInterval;
    if (!force && (this.checkInProgress || (now - this.lastCheckTime < minInterval))) {
      console.log('🔄 세션 체크 스킵 (중복 방지):', now - this.lastCheckTime, 'ms');
      return this.user !== null;
    }

    // 폼 제출 중이면 세션 체크 스킵 (자동 감지)
    if (this.isFormSubmitting && !force) {
      console.log('🔄 세션 체크 스킵 (폼 제출 중)');
      return this.user !== null;
    }

    // P0 hotfix 2026-06-12: force=true 동시 호출 시에도 진행 중 promise 공유 (current-user 9회 중복 호출 제거)
    // SessionProvider mount / MyPage loadUserInfo+loadSocialAccounts+loadWithdrawalStatus / ProfileSection /
    // UnifiedHeader / SessionIdleWarning 등이 force=true 로 동시에 호출해도 실제 fetch 는 1회로 합쳐짐.
    // 유휴 만료 재확인은 진행 중인 background 확인(refresh 로 세션을 되살릴 수 있음)에 합류하지 않는다.
    if (this.inflightCheckPromise && !idleExpiry) {
      console.log('🔄 세션 체크 dedup (진행 중 promise 공유)');
      return awaitSessionCheckWithCap(this, this.inflightCheckPromise);
    }

    const pending = this._performCheckSession(now, { background, idleExpiry, skipAuthGrace });
    this.inflightCheckPromise = pending;
    try {
      return await awaitSessionCheckWithCap(this, pending);
    } finally {
      if (this.inflightCheckPromise === pending) {
        this.inflightCheckPromise = null;
      }
    }
  }

  /**
   * 실제 current-user / session-info 호출 본문. 동시 force 호출 dedup 은 {@link checkSession} 에서 처리한다.
   *
   * @param {number} now 호출 시각(ms epoch)
   * @param {{ background?: boolean, idleExpiry?: boolean }} [options] {@link checkSession} 과 동일
   * @returns {Promise<boolean>} 세션 유효 여부
   */
  async _performCheckSession(now, { background = false, idleExpiry = false, skipAuthGrace = false } = {}) {
    this.checkInProgress = true;
    this.isLoading = true;
    this.notifyListeners(); // 로딩 시작 알림
    // 응답이 오기 전에 대시보드로 이동해도, 로그인 화면에서 시작한 확인이 /login 으로 되돌리지 않게 한다.
    const startedOnPublicPage = typeof window !== 'undefined'
      && isPublicSpaPath(window.location.pathname);
    // 응답이 TTL 뒤에 와도 요청 시작 시점의 grace 를 유지한다.
    // 첫 current-user 200 이 grace 플래그를 지우므로 fetch 전에 읽어 둔다.
    // OAuth requireServerVerify 는 skipAuthGrace 로 팬텀 soft-skip 을 막는다.
    const authGraceAtStart = skipAuthGrace ? false : isWithinAuthGraceWindow(now);

    try {
      console.log('🔍 세션 확인 시작...');

      // 먼저 current-user로 시도 (더 안정적)
      let userResponse;
      try {
        // getDefaultApiHeaders를 사용하여 tenantId 헤더 자동 포함
        const headers = buildSessionProbeHeaders(idleExpiry);

        userResponse = await fetch(`${API_BASE_URL}/api/v1/auth/current-user`, {
          credentials: 'include',
          method: 'GET',
          mode: 'cors',
          cache: 'no-store',
          signal: createSessionCheckAbortSignal(),
          headers
        });
      } catch (fetchError) {
        console.log('🔍 세션 확인 fetch 실패:', fetchError.message);
        if (isTransientNetworkError(fetchError)) {
          this.lastCheckTime = now;
          notifyTransientNetworkIssue();
          this.notifyListeners();
          return this.user !== null;
        }
        this.user = null;
        this.sessionInfo = null;
        this.lastCheckTime = now;
        this.notifyListeners();
        return false;
      }

      // 401 오류 시 — 중복 로그인 종료는 항상 킥. 그 외 grace·백그라운드는 사용자 유지.
      // 일반 401 은 grace soft-skip, 아니면 refresh + explicit Bearer 재확인. post-refresh 401 만 킥.
      let duplicateTerminated = false;
      const readDuplicateTerminated = async(response) => {
        try {
          if (response && typeof response.json === 'function') {
            const unauthorizedBody = await response.json();
            return isDuplicateLoginTerminatedResponse(unauthorizedBody);
          }
        } catch (parseError) {
          console.log('🔍 401 본문 파싱 스킵:', parseError?.message);
        }
        return false;
      };

      if (userResponse.status === 401) {
        duplicateTerminated = await readDuplicateTerminated(userResponse);
        // 유휴 모달 카운트다운 만료 재확인. 연장 버튼을 누르지 않은 401 은
        // 로그인 직후 grace·refresh 부활·background 사용자 유지 대상이 아니다.
        // 사용자 정리는 하지 않는다. 모달이 logout() 으로 복귀 경로를 실은 로그인으로 보낸다.
        // 비활성 세션 401 에 중복 로그인 코드가 붙어 있어도 만료 로그아웃으로 본다.
        if (idleExpiry) {
          console.log('🔍 유휴 만료 재확인 401 - 만료 로그아웃(중복 로그인 사유 아님)');
          this.lastCheckTime = now;
          this.notifyListeners();
          return false;
        }
        // 중복 로그인 종료는 grace·백그라운드보다 우선해 /login?reason=duplicate-login 으로 보낸다.
        if (!duplicateTerminated && !skipAuthGrace
            && (authGraceAtStart || isWithinAuthGraceWindow())) {
          console.log('🔍 auth grace TTL 창 - 리다이렉트 스킵 (토큰 유지)');
          this.lastCheckTime = now;
          this.notifyListeners();
          return false;
        }

        if (!duplicateTerminated && (hasStoredAccessToken() || hasStoredRefreshToken())) {
          const { refreshAccessTokenPair } = await import('./authTokenRefresh');
          const refreshed = await refreshAccessTokenPair();
          if (refreshed) {
            try {
              userResponse = await fetch(`${API_BASE_URL}/api/v1/auth/current-user`, {
                credentials: 'include',
                method: 'GET',
                mode: 'cors',
                cache: 'no-store',
                signal: createSessionCheckAbortSignal(),
                headers: {
                  ...getDefaultApiHeaders(),
                  Authorization: `Bearer ${refreshed.accessToken}`
                }
              });
            } catch (retryFetchError) {
              console.log('🔍 토큰 갱신 후 세션 재확인 fetch 실패:', retryFetchError.message);
              if (isTransientNetworkError(retryFetchError)) {
                this.lastCheckTime = now;
                notifyTransientNetworkIssue();
                this.notifyListeners();
                return this.user !== null;
              }
              userResponse = { status: 401, ok: false };
            }
            if (userResponse.status >= 500) {
              console.warn('🔍 refresh 후 current-user 서버 오류:', userResponse.status);
              this.lastCheckTime = now;
              notifyTransientNetworkIssue();
              this.notifyListeners();
              return this.user !== null;
            }
            if (userResponse.status === 401) {
              duplicateTerminated = await readDuplicateTerminated(userResponse);
            }
          }
          // refreshed == null → 아래 401 킥 (grace 밖·비중복). justRefreshed 창으로 soft-skip 하지 않는다.
        }
      }

      if (userResponse.status === 401) {
        console.log('🔍 세션 확인 실패: 401 Unauthorized');

        // 백그라운드 확인은 이미 무효화된 HttpSession 을 본 것만으로 앱 전체를 /login 으로 보내지 않는다.
        // 실제 만료는 사용자 요청(ajax 재검증)·유휴 모달·새로고침(foreground 확인)에서 판정된다.
        // keep-user=true → 유지. keep-user=false → 무토큰 팬텀만 clear+kick (정상 세션·토큰 보유는 킥 안 함).
        // SessionContext silent 주석(401 이어도 /login 리다이렉트 없음) 과 정합.
        if (background && !duplicateTerminated) {
          await loadSessionSecurityFlags();
          if (isBackground401KeepUser()) {
            console.log('🔍 백그라운드 세션 확인 401 - 사용자 유지(keep-user=true)');
            this.lastCheckTime = now;
            this.notifyListeners();
            return false;
          }
          const hasTokens = hasStoredAccessToken() || hasStoredRefreshToken();
          if (hasTokens) {
            console.log('🔍 백그라운드 세션 확인 401 - 토큰 보유, 킥 생략(keep-user=false)');
            this.lastCheckTime = now;
            this.notifyListeners();
            return false;
          }
          console.log('🔍 백그라운드 세션 확인 401 - 무토큰 팬텀, 사용자 클리어');
        }

        // clear 전에 만료 여부를 고정한다. 비활성 세션 401 의 중복 로그인 코드를
        // 이미 만료된 로컬 세션에 붙이지 않기 위함이다.
        const expiryLogout = isLocalSessionExpired(this.sessionInfo);
        this.user = null;
        this.sessionInfo = null;
        this.lastVerifiedAt = 0;
        clearStoredSessionExpiry();
        this.lastCheckTime = now;
        this.notifyListeners();

        // 환경변수로 리다이렉트 제어 (개발 시 필요하면 .env에서 false 설정)
        const ENABLE_AUTH_REDIRECT = process.env.REACT_APP_ENABLE_AUTH_REDIRECT !== 'false';
        const isLocalEnv = window.location.hostname === 'localhost' || window.location.hostname === '127.0.0.1';
        
        if (isLocalEnv && !ENABLE_AUTH_REDIRECT) {
          console.log('🔍 로컬 환경 - 401 리다이렉트 스킵 (환경변수 설정)');
          return false;
        }

        // 확인을 시작한 경로가 공개 페이지면, 그 사이 대시보드로 넘어갔어도 여기서 킥하지 않는다.
        const currentPath = window.location.pathname;
        const isPublicPage = isPublicSpaPath(currentPath);

        // post-refresh retry 401 / refresh 실패 / 토큰 없음 — grace 재검사 없이 확정 킥
        // (방금 markJustRefreshed 된 창으로 soft-skip 하면 안 됨)
        if (!isPublicPage && !startedOnPublicPage) {
          console.log('🔍 로그인 페이지로 리다이렉트 (서브도메인 유지)');
          // 401(유휴 만료 등): 강제 연장 없이 클라이언트 인증 상태 정리 후 이동.
          // 로컬 세션이 이미 만료면 중복 로그인 코드가 있어도 만료 리다이렉트(복귀 경로 유지).
          this.applyClientLogoutCleanupPreserveSubdomain();
          if (duplicateTerminated && !expiryLogout) {
            redirectToLoginPageOnce({ search: DUPLICATE_LOGIN_REDIRECT_SEARCH });
          } else if (expiryLogout) {
            redirectToLoginPageOnce({ expiry: true });
          } else {
            redirectToLoginPageOnce();
          }
        } else {
          console.log('🔍 공개 페이지에 있음 - 리다이렉트 스킵');
        }
        return false;
      }

      if (userResponse.ok) {
        // justLoggedIn 은 TTL(20초)까지 유지한다. 여기서 지우면 직후 대시보드 병렬 401 이
        // 방금 성공한 로그인을 /login 으로 보낸다. justRefreshed 만 성공 확인 후 제거한다.
        clearJustRefreshed();
        const userResponseData = await userResponse.json();
        const newUser = unwrapApiResponseData(userResponseData);

        // 기존 사용자 정보가 있으면 role/permissionGroupCodes·휴대폰 게이트 필드 보존 (서버 미반환 시)
        if (this.user) {
          if (this.user.role && !newUser.role) {
            newUser.role = this.user.role;
          }
          if (Array.isArray(this.user.permissionGroupCodes) && !Array.isArray(newUser.permissionGroupCodes)) {
            newUser.permissionGroupCodes = this.user.permissionGroupCodes;
          }
          if (this.user.counselingEnabled != null && newUser.counselingEnabled == null) {
            newUser.counselingEnabled = this.user.counselingEnabled;
          }
          if (Array.isArray(this.user.availableRoles) && !Array.isArray(newUser.availableRoles)) {
            newUser.availableRoles = this.user.availableRoles;
          }
          if (this.user.hasOperatorRole != null && newUser.hasOperatorRole == null) {
            newUser.hasOperatorRole = this.user.hasOperatorRole;
          }
          if (this.user.hasCounselorRole != null && newUser.hasCounselorRole == null) {
            newUser.hasCounselorRole = this.user.hasCounselorRole;
          }
          // PortOne soft-refresh: current-user 가 phone 필드를 빼먹으면 게이트가 stale 로 막힘
          this._preservePhoneGateFieldsFromPreviousUser(this.user, newUser);
        }
        if (!Array.isArray(newUser.permissionGroupCodes)) {
          newUser.permissionGroupCodes = [];
        }

        this.user = newUser;
        this.lastVerifiedAt = now;
        // 새 인증 세션 확정 시 로그아웃 사이클 리셋.
        // 포스트 로그아웃 게이트용 LOGOUT_SERVER_OK 가 남아 있으면 invalidate 스킵을 위해 유지.
        if (!this._readPersistedLogoutServerOk()) {
          this._resetServerLogoutCycle({ clearPersisted: false });
        }
        console.log('✅ 사용자 정보 로드 완료:', { userId: this.user?.id });

        // 세션 정보(비활성 타임아웃·마지막 접근 시각 등) — idle 경고용으로 항상 동기화
        try {
          console.log('🔍 세션 정보 요청:', `${API_BASE_URL}/api/v1/auth/session-info`);
          const sessionHeaders = buildSessionProbeHeaders(idleExpiry);
          const sessionResponse = await fetch(`${API_BASE_URL}/api/v1/auth/session-info`, {
            credentials: 'include',
            method: 'GET',
            mode: 'cors',
            cache: 'no-store',
            signal: createSessionCheckAbortSignal(),
            headers: sessionHeaders
          });
          if (sessionResponse.ok) {
            const sessionResponseData = await sessionResponse.json();
            const sessionData = unwrapApiResponseData(sessionResponseData);
            // clientReceivedAt + lastAccessed≈serverNow: UI 잔여 리필 SSOT
            this.sessionInfo = normalizeSessionInfoForClient(sessionData);
            // storage 폴백 만료 시각도 함께 슬라이딩 (로그인 시각 기준 절대 4h 두 번째 시계 방지)
            syncStoredSessionExpiry(this.sessionInfo);
            console.log('✅ 세션 정보도 로드 완료, 존재:', !!this.sessionInfo);
          }
        } catch (sessionError) {
          console.warn('⚠️ 세션 정보 로드 실패 (무시):', sessionError);
        }
      } else {
        // 401이 아닌 다른 오류만 로그에 표시
        if (userResponse.status !== 401) {
          console.log('❌ 사용자 정보 확인 실패:', userResponse.status);
        }
        // 기존 사용자 정보가 있으면 보존 (더 관대하게 처리)
        if (this.user && this.user.role) {
          console.log('🔄 서버 오류지만 기존 사용자 정보 보존:', this.user.role);
          // 사용자 정보는 그대로 유지
        } else {
          this.user = null;
          this.sessionInfo = null;
        }
      }

      this.lastCheckTime = now;
      this.notifyListeners();
      return this.user !== null;

    } catch (error) {
      if (isTransientNetworkError(error)) {
        console.log('ℹ️ 세션 확인 중 일시적 네트워크 오류 - 로그인 상태 유지');
        const ENABLE_AUTH_REDIRECT = process.env.REACT_APP_ENABLE_AUTH_REDIRECT !== 'false';
        const isLocalEnv = window.location.hostname === 'localhost' || window.location.hostname === '127.0.0.1';
        if (!(isLocalEnv && !ENABLE_AUTH_REDIRECT)) {
          const currentPath = window.location.pathname;
          const isPublicPage = isPublicSpaPath(currentPath) || startedOnPublicPage;
          if (!isPublicPage) {
            notifyTransientNetworkIssue();
          }
        }
        this.lastCheckTime = now;
        this.notifyListeners();
        return this.user !== null;
      } else if (error.message && error.message.includes('401')) {
        // 401 오류는 정상적인 상황이므로 콘솔에 오류로 표시하지 않음
        // 조용히 처리
      } else {
        console.error('❌ 세션 확인 중 예외 발생:', error);
      }

      // 기존 사용자 정보가 있으면 보존
      if (!this.user || !this.user.role) {
        this.user = null;
        this.sessionInfo = null;
      } else {
        console.log('🔄 예외 발생했지만 기존 사용자 정보 보존:', this.user.role);
        // 기존 사용자 정보가 있으면 로그인 상태 유지
        return true;
      }

      this.notifyListeners();
      return this.user !== null;
    } finally {
      this.isLoading = false;
      this.checkInProgress = false;
      this.notifyListeners(); // 로딩 완료 알림
    }
  }

  /**
   * sessionStorage 에 남은 서버 logout 성공 표시를 읽는다.
   * @returns {boolean}
   */
  _readPersistedLogoutServerOk() {
    try {
      return sessionStorage.getItem(LOGOUT_SERVER_OK_KEY) === '1';
    } catch {
      return false;
    }
  }

  /**
   * 서버 logout POST 사이클 플래그 리셋.
   * @param {{ clearPersisted?: boolean }} [options] clearPersisted=false 이면
   *   메모리만 리셋(포스트 로그아웃 게이트 invalidate 가 storage 로 스킵 가능).
   * @returns {void}
   */
  _resetServerLogoutCycle({ clearPersisted = true } = {}) {
    this._logoutCompletedOk = false;
    this._logoutInFlight = null;
    if (clearPersisted) {
      try {
        sessionStorage.removeItem(LOGOUT_SERVER_OK_KEY);
      } catch {
        /* private mode 등 */
      }
    }
  }

  /**
   * POST /api/v1/auth/logout 단일 진입점.
   * in-flight Promise 공유, 이번 사이클에서 이미 성공한 POST 가 있으면 fetch 없이 resolve.
   *
   * @returns {Promise<{ ok: boolean, skipped?: boolean, status?: number, error?: unknown }>}
   */
  _requestServerLogoutOnce() {
    if (this._logoutCompletedOk || this._readPersistedLogoutServerOk()) {
      this._logoutCompletedOk = true;
      return Promise.resolve({ ok: true, skipped: true });
    }
    if (this._logoutInFlight) {
      return this._logoutInFlight;
    }

    this._logoutInFlight = (async() => {
      try {
        const csrfToken = this.getCsrfToken();
        const headers = getDefaultApiHeadersWithCsrf(csrfToken, {
          'X-Requested-With': 'XMLHttpRequest'
        });
        const response = await fetch(`${API_BASE_URL}/api/v1/auth/logout`, {
          method: 'POST',
          credentials: 'include',
          headers
        });
        if (response.ok) {
          this._logoutCompletedOk = true;
          return { ok: true, skipped: false };
        }
        return { ok: false, skipped: false, status: response.status };
      } catch (error) {
        return { ok: false, skipped: false, error };
      } finally {
        this._logoutInFlight = null;
      }
    })();

    return this._logoutInFlight;
  }

  /**
   * 로그아웃 직후 /login 로드 시에도 서버 세션 쿠키가 남으면 current-user 200으로
   * SessionProvider가 사용자를 복원해 대시보드로 튕기는 문제를 막기 위한 일회성 플래그.
   * 서버 logout 이 이미 성공했으면 LOGOUT_SERVER_OK 도 함께 남겨 invalidate 가 no-op 하게 한다.
   */
  setPostLogoutGateBeforeRedirect() {
    try {
      sessionStorage.setItem(POST_LOGOUT_GATE_KEY, '1');
      if (this._logoutCompletedOk) {
        sessionStorage.setItem(LOGOUT_SERVER_OK_KEY, '1');
      }
    } catch {
      /* private mode 등 */
    }
  }

  /**
   * @returns {boolean} 플래그가 있었으면 true(동시에 제거)
   */
  consumePostLogoutGate() {
    try {
      if (sessionStorage.getItem(POST_LOGOUT_GATE_KEY) !== '1') {
        return false;
      }
      sessionStorage.removeItem(POST_LOGOUT_GATE_KEY);
      return true;
    } catch {
      return false;
    }
  }

  /**
   * 네비게이션 없이 클라이언트 인증 상태만 정리. 테넌트 서브도메인 힌트는 유지.
   */
  applyClientLogoutCleanupPreserveSubdomain() {
    this.user = null;
    this.sessionInfo = null;
    // 상담일지 초안: 레거시 평문 키 + 세션 암호화 백업(IndexedDB·메모리) 제거.
    // 401 보관 백업은 남긴다 — 이 정리는 세션 만료·중복 로그인 종료에서도 불리며, 401 직전 입력을
    // 재로그인 뒤 복원하기 위함이다. 명시적 로그아웃은 logout() 이 먼저 전량 삭제한다.
    // IndexedDB 삭제는 비동기라 반환 Promise 를 넘겨 호출자가 끝까지 기다릴 수 있게 한다
    // (로그아웃 리다이렉트가 먼저 일어나면 삭제가 중단되어 본문 백업이 단말에 남는다).
    purgeAllLegacyConsultationLogLocalDrafts();
    const draftBackupPurge = purgeAllDraftBackups({ keepRescue: true });
    clearStoredSessionExpiry();
    this.lastCheckTime = 0;
    this.lastVerifiedAt = 0;
    this.checkInProgress = false;

    localStorage.removeItem('user');
    localStorage.removeItem('userInfo');
    localStorage.removeItem('sessionId');
    localStorage.removeItem('sessionInfo');
    localStorage.removeItem('accessToken');
    localStorage.removeItem('refreshToken');

    const preserved = {
      subdomain_tenant_id: sessionStorage.getItem('subdomain_tenant_id'),
      subdomain: sessionStorage.getItem('subdomain'),
      subdomain_tenant_name: sessionStorage.getItem('subdomain_tenant_name')
    };
    sessionStorage.clear();
    if (preserved.subdomain_tenant_id) {
      sessionStorage.setItem('subdomain_tenant_id', preserved.subdomain_tenant_id);
    }
    if (preserved.subdomain) {
      sessionStorage.setItem('subdomain', preserved.subdomain);
    }
    if (preserved.subdomain_tenant_name) {
      sessionStorage.setItem('subdomain_tenant_name', preserved.subdomain_tenant_name);
    }

    document.cookie = 'JSESSIONID=; expires=Thu, 01 Jan 1970 00:00:00 UTC; path=/;';
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 UTC; path=/;';
    document.cookie = '_csrf=; expires=Thu, 01 Jan 1970 00:00:00 UTC; path=/;';

    this.notifyListeners();

    return draftBackupPurge;
  }

  /** 로그아웃 게이트: 남은 서버 세션 한 번 더 무효화 시도(리다이렉트 없음) */
  async postLogoutInvalidateServerSession() {
    try {
      const result = await this._requestServerLogoutOnce();
      if (result.skipped) {
        console.log('✅ 로그아웃 게이트: 서버 로그아웃 이미 완료 — 재무효화 스킵');
        return;
      }
      if (result.ok) {
        console.log('✅ 로그아웃 게이트: 서버 세션 재무효화 성공');
      } else if (result.error) {
        console.warn('⚠️ 로그아웃 게이트: 서버 무효화 요청 실패(무시)', result.error);
      } else {
        console.warn('⚠️ 로그아웃 게이트: 서버 응답', result.status);
      }
    } catch (e) {
      console.warn('⚠️ 로그아웃 게이트: 서버 무효화 요청 실패(무시)', e);
    }
  }

  /**
   * 로그아웃.
   *
   * @param {{ preserveReturnPath?: boolean, reason?: string, returnPath?: string }} [options]
   *   유휴/세션 만료 자동 로그아웃만 {@code preserveReturnPath: true} 또는
   *   {@code reason: SESSION_LOGOUT_REASON.SESSION_EXPIRY}. 수동 로그아웃은 인자 없이 호출.
   *   {@code returnPath} 는 이동 전에 잡아 둔 pathname+search. 없으면 지금 주소를 쓴다.
   */
  async logout(options = {}) {
    // sessionStorage.clear 전에 복귀 경로를 확정한다(만료 보존 시에만 사용).
    // 저장은 clear 이후에 한다. 정리가 mg.loginReturnPath 를 지우지 않게.
    const loginSearch = buildPostLogoutLoginSearch(options);
    const preserveReturnPath = options.preserveReturnPath === true
      || options.reason === SESSION_LOGOUT_REASON.SESSION_EXPIRY;
    const safeReturnPath = preserveReturnPath ? resolvePostLogoutReturnPath(options) : '';
    const preservedForRedirect = {
      subdomain_tenant_id: sessionStorage.getItem('subdomain_tenant_id'),
      subdomain: sessionStorage.getItem('subdomain'),
      subdomain_tenant_name: sessionStorage.getItem('subdomain_tenant_name')
    };
    // 상담일지 초안(레거시 평문 키 + IndexedDB 암호화 백업)을 서버 로그아웃 전에 끝까지 지운다.
    // 서버 응답 대기 중 탭을 닫아도 본문 백업이 단말에 남지 않게 하기 위함이다.
    try {
      purgeAllLegacyConsultationLogLocalDrafts();
      await purgeAllDraftBackups();
    } catch (purgeError) {
      console.warn('⚠️ 상담일지 초안 백업 삭제 실패(로그아웃은 계속):', purgeError);
    }
    try {
      console.log('🔓 로그아웃 시작...');
      // CSRF: _requestServerLogoutOnce → getDefaultApiHeadersWithCsrf (X-XSRF-TOKEN)
      const result = await this._requestServerLogoutOnce();
      if (result.ok) {
        console.log(result.skipped
          ? '✅ 서버 로그아웃 이미 완료(스킵)'
          : '✅ 서버 로그아웃 완료');
      } else if (result.error) {
        console.error('❌ 서버 로그아웃 실패:', result.error);
      } else {
        console.warn('⚠️ 서버 로그아웃 응답 오류:', result.status);
      }
    } catch (error) {
      console.error('❌ 서버 로그아웃 실패:', error);
      // 서버 로그아웃 실패해도 클라이언트 로그아웃은 진행
    } finally {
      // IndexedDB 초안 백업 삭제가 끝난 뒤에 리다이렉트한다.
      // 리다이렉트가 먼저면 삭제 트랜잭션이 끊겨 상담 본문 백업이 단말에 남는다.
      try {
        await this.applyClientLogoutCleanupPreserveSubdomain();
      } catch (purgeError) {
        console.warn('⚠️ 상담일지 초안 백업 삭제 실패(로그아웃은 계속):', purgeError);
      }
      if (safeReturnPath) {
        rememberLoginReturnPath(safeReturnPath);
      }

      console.log('✅ 클라이언트 로그아웃 완료');

      // 로그인 페이지로 리다이렉트 (서브도메인별로 이동 - 서브도메인 필수)
      console.log('🔍 로그인 페이지로 리다이렉트 (서브도메인별 이동)');
      this.setPostLogoutGateBeforeRedirect();

      // 로컬 환경: 현재 origin 유지 (subdomainUtils와 동일 기준)
      if (isLocalhost()) {
        console.log('✅ 로컬 환경 - 현재 origin 유지:', window.location.origin);
        window.location.replace(`${window.location.origin}/login${loginSearch}`);
      } else {
        let targetSubdomain = getTenantSubdomainFromHost();
        if (targetSubdomain) {
          console.log('✅ 현재 호스트에서 테넌트 서브도메인 추출:', targetSubdomain);
        } else if (preservedForRedirect.subdomain) {
          targetSubdomain = preservedForRedirect.subdomain;
          console.log('✅ 보존된 서브도메인 사용:', targetSubdomain);
        }

        if (targetSubdomain) {
          const baseUrl = buildTenantAuthBaseUrl(targetSubdomain);
          const logoutUrl = baseUrl
            ? `${baseUrl}/login${loginSearch}`
            : `${window.location.origin}/login${loginSearch}`;
          console.log('✅ 서브도메인으로 이동:', logoutUrl);
          window.location.replace(logoutUrl);
        } else {
          console.error('❌ 서브도메인 정보 없음 - 로그인 페이지로 이동 불가');
          const errorParams = new URLSearchParams();
          errorParams.set(LOGOUT_REDIRECT_QUERY.PARAM, LOGOUT_REDIRECT_QUERY.ERROR);
          errorParams.set(
            'message',
            '서브도메인 정보가 없습니다. 올바른 서브도메인으로 접속해주세요. 예: mindgarden.dev.core-solution.co.kr'
          );
          const errorUrl = `${window.location.origin}/login?${errorParams.toString()}`;
          window.location.replace(errorUrl);
        }
      }
    }
  }

  // CSRF 토큰 가져오기
  getCsrfToken() {
    // 쿠키에서 CSRF 토큰 찾기 (여러 가능한 이름 확인)
    const cookies = document.cookie.split(';');
    for (const cookie of cookies) {
      const [name, value] = cookie.trim().split('=');
      if (name === 'XSRF-TOKEN' || name === '_csrf' || name === 'csrfToken') {
        return decodeURIComponent(value);
      }
    }

    // 쿠키에서 찾지 못한 경우 메타 태그에서 찾기
    const csrfMeta = document.querySelector('meta[name="_csrf"]');
    if (csrfMeta) {
      return csrfMeta.getAttribute('content');
    }

    // 모두 찾지 못한 경우 빈 문자열 반환 (쿠키 원문 로그 금지)
    console.warn('⚠️ CSRF 토큰을 찾을 수 없습니다.');
    return '';
  }

  // 세션 강제 초기화 (서버 + 클라이언트)
  async forceClearSession() {
    try {
      console.log('🧹 세션 강제 초기화 시작...');

      // 서버 세션 초기화
      await fetch(`${API_BASE_URL}/api/v1/auth/clear-session`, {
        method: 'POST',
        credentials: 'include'
      });

      // 클라이언트 저장소 초기화
      localStorage.clear();
      sessionStorage.clear();

      // 메모리 상태 초기화
      this.user = null;
      this.sessionInfo = null;
      this.lastCheckTime = 0;
      this.lastVerifiedAt = 0;

      this.notifyListeners();
      console.log('✅ 세션 강제 초기화 완료');

    } catch (error) {
      console.error('세션 강제 초기화 실패:', error);
      // 서버 요청이 실패해도 클라이언트는 초기화
      localStorage.clear();
      sessionStorage.clear();
      this.user = null;
      this.sessionInfo = null;
      this.lastCheckTime = 0;
      this.lastVerifiedAt = 0;
      this.notifyListeners();
    }
  }

  // localStorage 정리 (개발자 도구용)
  clearLocalStorage() {
    console.log('🧹 localStorage 정리 중...');
    localStorage.clear();
    sessionStorage.clear();
    this.user = null;
    this.sessionInfo = null;
    this.lastCheckTime = 0;
    this.lastVerifiedAt = 0;
    this.notifyListeners();
    console.log('✅ localStorage 정리 완료');
  }

  // 상태 변경 리스너
  addListener(callback) {
    this.listeners.push(callback);
  }

  removeListener(callback) {
    this.listeners = this.listeners.filter(listener => listener !== callback);
  }

  notifyListeners() {
    const currentState = {
      user: this.user,
      sessionInfo: this.sessionInfo,
      isLoading: this.isLoading
    };

    console.log('📢 세션 상태 알림:', currentState);
    this.listeners.forEach(callback => {
      callback(currentState);
    });
  }

  /**
   * current-user 응답이 phone·verified 를 null/undefined 로 주면 이전 세션 값을 유지한다.
   * 서버 true 우선. 서버가 명시적 false 를 주면 존중한다 (OAuth VERIFIED SSOT 반영 후
   * FE/BE 역전으로 CTA 가 숨겨지거나 prepare 가 실패하는 desync 방지).
   * 보존은 서버가 verified 필드를 생략(null/undefined)한 경우에만.
   *
   * @param {object} previousUser
   * @param {object} newUser
   * @returns {void}
   */
  _preservePhoneGateFieldsFromPreviousUser(previousUser, newUser) {
    if (!previousUser || !newUser || typeof previousUser !== 'object' || typeof newUser !== 'object') {
      return;
    }
    const phoneKeys = ['phone', 'phoneNumber', 'mobile', 'phoneVerifiedAt'];
    phoneKeys.forEach((key) => {
      if (newUser[key] == null && previousUser[key] != null) {
        newUser[key] = previousUser[key];
      }
    });

    const serverVerifiedTrue =
      newUser.isPhoneVerified === true || newUser.phoneVerified === true;
    const serverVerifiedAbsent =
      newUser.isPhoneVerified == null && newUser.phoneVerified == null;
    const previousVerifiedTrue =
      previousUser.isPhoneVerified === true || previousUser.phoneVerified === true;

    if (serverVerifiedTrue) {
      newUser.isPhoneVerified = true;
      newUser.phoneVerified = true;
      return;
    }
    if (serverVerifiedAbsent && previousVerifiedTrue) {
      newUser.isPhoneVerified = true;
      newUser.phoneVerified = true;
      return;
    }
    // 서버 명시적 false — 덮어쓰지 않음 (truthful isPhoneVerified SSOT)
  }

  // 사용자 정보 설정 (로그인 시 사용)
  setUser(user, tokens = null) {
    // 계정 전환: 이전 사용자의 상담일지 초안 백업·레거시 평문 키를 먼저 제거
    const previousUserId = this.user?.id;
    const nextUserId = user?.id;
    if (previousUserId != null && nextUserId != null && String(previousUserId) !== String(nextUserId)) {
      purgeAllLegacyConsultationLogLocalDrafts();
      void purgeAllDraftBackups();
    } else if (previousUserId == null && nextUserId != null) {
      // 새로고침·재로그인 직후: 이 단말에 남은 다른 사용자의 401 보관 백업만 정리한다.
      void purgeRescueBackupsOfOtherUsers(nextUserId);
    }
    this.user = user;
    this.sessionInfo = null; // 서버에서 가져올 예정

    // 사용자 정보를 localStorage에 저장
    if (user) {
      // 새 로그인 사이클 — 다음 로그아웃이 다시 서버 POST 가능
      this._resetServerLogoutCycle();
      localStorage.setItem('userInfo', JSON.stringify(user));
    }

    // 토큰·세션ID: 비어 있지 않은 문자열만 기록 (sessionId만 넘긴 호출이 "undefined" 문자열을 쓰지 않도록)
    if (tokens && typeof tokens === 'object') {
      if (typeof tokens.accessToken === 'string' && tokens.accessToken.length > 0) {
        localStorage.setItem('accessToken', tokens.accessToken);
      }
      if (typeof tokens.refreshToken === 'string' && tokens.refreshToken.length > 0) {
        localStorage.setItem('refreshToken', tokens.refreshToken);
      }
      if (typeof tokens.sessionId === 'string' && tokens.sessionId.length > 0) {
        localStorage.setItem('sessionId', tokens.sessionId);
      }
    }

    this.notifyListeners();
    console.log('✅ sessionManager에 사용자 정보 설정:', { userId: user?.id });
    console.log('🔍 tenantId 확인:', user?.tenantId || '없음');
  }

  // Getter 메서드들
  /**
   * 마지막으로 current-user 200 을 받은 시각(ms). 401·네트워크 실패로 찍힌 lastCheckTime 과 구분한다.
   *
   * @returns {number}
   */
  getLastVerifiedAt() {
    return this.lastVerifiedAt || 0;
  }

  getUser() {
    // sessionManager의 user만 반환 (서버 응답 우선)
    // localStorage는 백업으로만 사용하지 않음
    return this.user;
  }

  getSessionInfo() { return this.sessionInfo; }
  getLastCheckTime() { return this.lastCheckTime; }
  isLoading() { return this.isLoading; }

  isLoggedIn() {
    // sessionManager의 user만 확인 (서버 응답 우선)
    return this.user !== null;
  }

  // 현재 테넌트 역할 정보 반환
  getCurrentTenantRole() {
    if (!this.user) {
      return null;
    }

    // 사용자 정보에서 currentTenantRole 또는 tenantRole 추출
    return this.user.currentTenantRole ||
      this.user.tenantRole ||
      (this.user.currentTenantRoleId ? { tenantRoleId: this.user.currentTenantRoleId } : null);
  }

  // 프로필 수정 시작 (세션 체크 일시 중지)
  startProfileEditing() {
    this.isProfileEditing = true;
    console.log('📝 프로필 수정 시작 - 세션 체크 일시 중지');
  }

  // 프로필 수정 종료 (세션 체크 재개)
  endProfileEditing() {
    this.isProfileEditing = false;
    console.log('✅ 프로필 수정 종료 - 세션 체크 재개');
    // 프로필 수정 완료 후 즉시 세션 체크
    this.checkSession(true, { background: true });
  }

  // 폼 제출 시작 (자동 감지)
  startFormSubmit() {
    this.formSubmitCount++;
    this.isFormSubmitting = true;
    console.log(`📝 폼 제출 시작 (${this.formSubmitCount}번째) - 세션 체크 일시 중지`);
  }

  // 폼 제출 종료 (자동 감지)
  endFormSubmit() {
    this.formSubmitCount = Math.max(0, this.formSubmitCount - 1);
    if (this.formSubmitCount === 0) {
      this.isFormSubmitting = false;
      console.log('✅ 모든 폼 제출 완료 - 세션 체크 재개');
      // 폼 제출 완료 후 즉시 세션 체크 (로그인 POST 직후 401 로 /login 하드 킥 금지)
      this.checkSession(true, { background: true });
    } else {
      console.log(`⏳ 폼 제출 진행 중 (${this.formSubmitCount}개 남음)`);
    }
  }

  // 페이지 이동 중인지 확인
  isPageNavigation() {
    return this.isFormSubmitting || this.isProfileEditing;
  }
}

// 싱글톤 인스턴스
export const sessionManager = new SessionManager();

// apiHeaders·대시보드 등 동기 경로에서 window.sessionManager를 참조함
if (typeof window !== 'undefined') {
  window.sessionManager = sessionManager;
}

export default sessionManager;
