/**
 * NotificationService — expo-notifications 기반 푸시 알림 통합 서비스
 * 토큰 등록/해제 + 포그라운드 핸들러 + 탭 라우팅 + 설정 연동
 *
 * 역할 분담(문서 고정, 본 파일은 계약·클라이언트 수신측만 유지):
 * - `docs/project-management/EXPO_NATIVE_APP_PLAN.md` **11.1** 게이트 표의 **푸시** 행:
 *   `NotificationService`·푸시 토큰 API 계약을 Phase 3 잔여로 명시하고,
 *   **Expo Phase 4(푸시+오프라인)** 본 트랙과의 경계를 둔다.
 * - 동 문서 **Phase 4: 푸시 알림 완성 + 오프라인 지원**(`core-coder`):
 *   12종 시나리오 **서버 발화·스케줄링**, FCM/토큰 **주기 갱신**(expo-background-task),
 *   오프라인·동기화·캐시 정리 등은 Phase 4 배치에서 다룬다.
 *   웹 기획서 `CONSULTANT_CLIENT_APP_PLAN.md`의 **Phase 4** 번호는
 *   「마음 날씨·마음 정원」(3-F·3-G) 의미로 **본 Expo Phase 4와 다름**(문서 주석 참고).
 *
 * @author MindGarden
 * @since 2026-05-12
 */
import * as Notifications from 'expo-notifications';
import * as Device from 'expo-device';
import { Linking, Platform } from 'react-native';
import Constants from 'expo-constants';
import { router } from 'expo-router';
import type { Href } from 'expo-router';
import { apiPost } from '../api/client';
import { PUSH_API } from '../api/endpoints';
import { queryClient } from '../api/queryClient';
import { NOTIFICATION_QUERY_KEYS } from '../api/hooks/useNotifications';
import { useAuthStore } from '../stores/useAuthStore';
import { resolveTenantIdForApi } from '@/utils/resolveTenantIdForApi';
import { useNotificationSettingsStore } from '../stores/useNotificationSettingsStore';
import { getScenarioByType } from '../constants/pushScenarios';
import { resolvePushNavigationRoute } from '../utils/pushNavigation';
import { showInAppToast } from '../components/organisms/InAppNotificationToast';
import { stripHtmlToPlainText } from '../utils/safeDisplay';
import {
  isAdminMobileShellRole,
  toClientConsultantMessagingRole,
  type AppAuthRole,
} from '@/utils/adminRole';
import { requestOsNotificationPermission } from '@/utils/notificationPermissionFlow';
import { PUSH_PERMISSION_COPY } from '@/constants/pushPermissionCopy';
import {
  PUSH_REGISTER_FAILURE_NOT_A_DEVICE,
  PUSH_REGISTER_FAILURE_PERMISSION_DENIED,
  shouldNotifyUserForPushRegisterFailure,
} from '@/constants/pushPermissionNotify';

/** 최근 registerToken 실패 reason — claim-retry 토스트 게이트용 (boolean 반환 API 유지) */
let lastRegisterTokenFailureReason: string | null = null;

/**
 * 백엔드가 푸시 발송 시 `system_notifications` 인박스에 row 를 적재한다(2026-05-26).
 * 푸시 수신·탭 응답 시점에 React Query 의 알림 캐시를 무효화하여 알림 센터가 즉시 새 row 를 보여준다.
 * `_layout.tsx` 의 `PersistQueryClientProvider` 가 같은 singleton 을 client prop 으로 받으므로
 * 모듈 최상위에서 import 한 `queryClient` 가 동일 인스턴스다.
 */
function invalidateNotificationInbox(): void {
  // QueryClient hydrate 전이거나 일시 오류여도 알림 라우팅 흐름을 막지 않도록 swallow.
  queryClient
    .invalidateQueries({ queryKey: NOTIFICATION_QUERY_KEYS.all })
    .catch(() => {
      /* noop */
    });
}

/**
 * P0 (2026-06-10) — 푸시 사용자 격리 디펜스.
 * 백엔드 {@code postExpoBatch} 가 토큰 단위로 동봉한 {@code data.recipientUserId} 를
 * 현재 로그인 사용자 PK 와 대조하여 mismatch 면 표시·라우팅·invalidate 를 모두 드롭한다.
 * 디바이스에 잔류한 이전 사용자 토큰으로 전송된 알림이 다음 사용자에게 보이는
 * 격리 위반(D-1 무력화)을 막는 마지막 방어선.
 *
 * <p>recipientUserId 가 없는 레거시 페이로드는 통과시켜 기존 동작과 호환을 유지한다.</p>
 *
 * @returns true → drop, false → 계속 처리
 */
function shouldDropForRecipientMismatch(data: Record<string, unknown> | null | undefined): boolean {
  if (!data) {
    return false;
  }
  const raw = data['recipientUserId'];
  if (raw === undefined || raw === null || raw === '') {
    return false;
  }
  const payloadUserId = Number(raw);
  if (!Number.isFinite(payloadUserId) || payloadUserId <= 0) {
    return false;
  }
  const currentUserId = useAuthStore.getState().user?.id;
  if (!currentUserId) {
    return false;
  }
  if (currentUserId === payloadUserId) {
    return false;
  }
  console.warn('[NotificationService] recipient mismatch — drop', {
    currentUserId,
    payloadUserId,
  });
  return true;
}

/** logcat·adb 추적용 — 토큰 원문·접두·길이 노출 금지(고정 마스크) */
export const PUSH_TOKEN_LOG_MASK = '***';

export function maskPushTokenForLog(token: string): string {
  const t = token.trim();
  if (!t) {
    return '(empty)';
  }
  return PUSH_TOKEN_LOG_MASK;
}

/** 릴리스 포함 — ReactNativeJS logcat 1줄 (토큰 마스킹, reason만) */
function logRegisterTokenOutcome(
  outcome: 'ok' | 'failed',
  detail: { reason?: string; token?: string | null },
): void {
  const payload: Record<string, string> = { outcome };
  if (detail.reason) {
    payload.reason = detail.reason;
  }
  if (detail.token) {
    payload.token = maskPushTokenForLog(detail.token);
  }
  console.warn('[NotificationService] registerToken', payload);
}

/**
 * 푸시 백엔드 계약(프론트·Expo 공통, 웹 `PushNotificationService` 동일 경로):
 * - `POST /api/v1/mobile/push-token/register` · `POST .../unregister` — 바디에 tenantId 포함(멀티테넌트).
 * - `GET|PUT /api/v1/mobile/push-settings` — 카테고리별 boolean 5종; 이 저장소에는 아직 Java 매핑이 없을 수 있음(404 시 무시).
 *
 * Spring에 위 API가 없으면 등록은 4xx로 실패할 수 있음 — 앱은 `registerToken` 실패를 삼키고
 * 로컬 알림 설정(MMKV)만 유지한다. 서버 푸시·스케줄러는 별도 백엔드 배치에서 구현한다.
 * (`CONSULTANT_CLIENT_APP_PLAN.md` 8절, `EXPO_NATIVE_APP_PLAN.md` Expo Phase 4 본 트랙)
 *
 * @see `expo-app/src/api/endpoints.ts` 의 PUSH_API 주석
 */
function navigateToSystemNotifications(role: AppAuthRole): void {
  if (isAdminMobileShellRole(role)) {
    try {
      router.push('/(admin)/(more)' as Href);
    } catch {
      // 잘못된 경로 무시
    }
    return;
  }
  const { user } = useAuthStore.getState();
  const shellRole = toClientConsultantMessagingRole(user ?? role);
  const path =
    shellRole === 'consultant'
      ? '/(consultant)/(more)/notifications'
      : '/(client)/(more)/notifications';
  try {
    router.push(path as Href);
  } catch {
    // 잘못된 경로 무시
  }
}

/**
 * 포그라운드 알림 핸들러:
 * 설정 카테고리 off면 OS 표시·사운드 억제.
 * on이면 OS 배너·리스트 없이 사운드·뱃지만 — 본문은 `setupForegroundHandler` 인앱 토스트.
 * 백그라운드 수신은 OS 알림 트레이(시스템).
 */
Notifications.setNotificationHandler({
  handleNotification: async (notification) => {
    const data = notification.request.content.data as Record<string, unknown> | null | undefined;
    // P0 디펜스: 수신자 불일치는 OS 표시(사운드·배지 포함) 도 모두 차단.
    if (shouldDropForRecipientMismatch(data)) {
      return {
        shouldShowAlert: false,
        shouldPlaySound: false,
        shouldSetBadge: false,
        shouldShowBanner: false,
        shouldShowList: false,
      };
    }
    const type = data?.type as string | undefined;
    if (type) {
      const scenario = getScenarioByType(type);
      const category = scenario?.settingsCategory ?? 'system';
      const { isEnabled } = useNotificationSettingsStore.getState();
      if (!isEnabled(category)) {
        return {
          shouldShowAlert: false,
          shouldPlaySound: false,
          shouldSetBadge: false,
          shouldShowBanner: false,
          shouldShowList: false,
        };
      }
    }

    /** OS 배너·리스트 없음 — 인앱 토스트만(`setupForegroundHandler`). 백그라운드는 OS 트레이. */
    return {
      shouldShowAlert: false,
      shouldPlaySound: true,
      shouldSetBadge: true,
      shouldShowBanner: false,
      shouldShowList: false,
    };
  },
});

function generateToastId(): string {
  return `toast-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
}

export type NotificationPermissionSnapshot = {
  granted: boolean;
  status: Notifications.PermissionStatus;
  canAskAgain: boolean;
};

/**
 * OS 알림 권한 상태 조회 (채널 생성 없음).
 */
export async function getNotificationPermissionSnapshot(): Promise<NotificationPermissionSnapshot> {
  const { status, canAskAgain } = await Notifications.getPermissionsAsync();
  return {
    granted: status === 'granted',
    status,
    canAskAgain: canAskAgain ?? true,
  };
}

/**
 * 거절·「다시 묻지 않음」 등으로 시스템 설정 이동이 필요할 때.
 */
export async function openNotificationSettings(): Promise<void> {
  await Linking.openSettings();
}

export const NotificationService = {
  /**
   * 푸시 알림 권한 요청 — Android는 채널을 먼저 만든 뒤 권한을 요청한다.
   */
  async requestPermission(): Promise<boolean> {
    if (!Device.isDevice) {
      return false;
    }

    return requestOsNotificationPermission();
  },

  /**
   * 디바이스 푸시 토큰 획득
   */
  async getDeviceToken(): Promise<string | null> {
    try {
      if (!Device.isDevice) {
        return null;
      }

      const token = await Notifications.getDevicePushTokenAsync();
      return token.data as string;
    } catch {
      return null;
    }
  },

  /**
   * Expo 푸시 토큰 획득 (Expo Push Service 경유)
   */
  async getExpoPushToken(): Promise<string | null> {
    try {
      const projectId = Constants.expoConfig?.extra?.eas?.projectId;
      if (!projectId) return null;

      const token = await Notifications.getExpoPushTokenAsync({ projectId });
      return token.data;
    } catch {
      return null;
    }
  },

  /**
   * 백엔드·Expo Push API `to` 필드에 맞는 토큰을 한 경로로 해석.
   * EAS `projectId`가 있으면 `ExponentPushToken[...]`(`getExpoPushTokenAsync`)를 우선하고,
   * 없거나 실패 시에만 `getDevicePushTokenAsync` 네이티브 토큰으로 폴백한다.
   *
   * @returns 서버 `push_token`에 저장되는 문자열, 또는 null
   */
  async resolveBackendPushToken(): Promise<string | null> {
    const projectId = Constants.expoConfig?.extra?.eas?.projectId;
    if (projectId) {
      const expoToken = await this.getExpoPushToken();
      if (expoToken) return expoToken;
    }
    return this.getDeviceToken();
  },

  /**
   * 푸시 토큰을 서버에 등록
   * `POST /api/v1/mobile/push-token/register` — Spring 미구현 시 실패·false 반환(앱은 계속 동작).
   * 서버에는 `resolveBackendPushToken` 결과(통상 `ExponentPushToken[...]`, 폴백 시 네이티브 디바이스 토큰)가 저장된다.
   * 성공 시 서버가 동일 디바이스 토큰을 현재 userId 로 claim(이전 사용자 inactive)한다.
   */
  async registerToken(): Promise<boolean> {
    let resolvedToken: string | null = null;
    lastRegisterTokenFailureReason = null;
    const logFailure = (reason: string) => {
      lastRegisterTokenFailureReason = reason;
      logRegisterTokenOutcome('failed', { reason, token: resolvedToken });
    };

    try {
      // 시뮬레이터 등은 권한 거부와 구분 — 서버 호출 없이 not_a_device 로 종료
      if (!Device.isDevice) {
        logFailure(PUSH_REGISTER_FAILURE_NOT_A_DEVICE);
        return false;
      }

      const hasPermission = await this.requestPermission();
      if (!hasPermission) {
        logFailure(PUSH_REGISTER_FAILURE_PERMISSION_DENIED);
        return false;
      }

      resolvedToken = await this.resolveBackendPushToken();
      if (!resolvedToken) {
        logFailure('push_token_unavailable');
        return false;
      }

      const { user } = useAuthStore.getState();
      const tenantId = resolveTenantIdForApi().trim();

      if (!user?.id || !tenantId) {
        logFailure('auth_or_tenant_missing');
        return false;
      }

      await apiPost(PUSH_API.REGISTER_TOKEN, {
        userId: user.id,
        tenantId,
        token: resolvedToken,
        platform: Platform.OS,
        deviceInfo: {
          brand: Device.brand,
          modelName: Device.modelName,
          osName: Device.osName,
          osVersion: Device.osVersion,
        },
      });

      lastRegisterTokenFailureReason = null;
      logRegisterTokenOutcome('ok', { token: resolvedToken });
      return true;
    } catch (err) {
      const reason = err instanceof Error ? err.message : 'register_api_error';
      logFailure(reason);
      return false;
    }
  },

  /**
   * 로그인 claim — register 1회 + 실패 시(조치 가능 reason만) 토스트 후 재시도 1회.
   * 계정 전환 후 이전 상담사 active 토큰 잔존을 막기 위한 필수 경로.
   *
   * @param options.notifyUser 실패 안내 토스트 표시(기본 true). 시뮬레이터·API 오류 등은 로그만.
   * @returns 최종 등록 성공 여부
   */
  async registerTokenWithClaimRetry(options?: { notifyUser?: boolean }): Promise<boolean> {
    const notifyUser = options?.notifyUser !== false;
    const firstOk = await this.registerToken();
    if (firstOk) {
      return true;
    }
    const firstReason = lastRegisterTokenFailureReason ?? '';
    if (notifyUser && shouldNotifyUserForPushRegisterFailure(firstReason)) {
      showInAppToast({
        id: `${PUSH_PERMISSION_COPY.registerRetryToastId}-claim-${Date.now()}`,
        title: PUSH_PERMISSION_COPY.registerFailedTitle,
        body: PUSH_PERMISSION_COPY.registerFailedBody,
        icon: 'AlertTriangle',
      });
    }
    console.warn('[NotificationService] registerToken claim retry', { attempt: 2 });
    const retryOk = await this.registerToken();
    if (!retryOk) {
      const retryReason = lastRegisterTokenFailureReason ?? '';
      if (notifyUser && shouldNotifyUserForPushRegisterFailure(retryReason)) {
        showInAppToast({
          id: `${PUSH_PERMISSION_COPY.registerRetryToastId}-claim-final-${Date.now()}`,
          title: PUSH_PERMISSION_COPY.registerFailedTitle,
          body: PUSH_PERMISSION_COPY.registerFailedBody,
          icon: 'AlertTriangle',
        });
      }
    }
    return retryOk;
  },

  /**
   * 푸시 토큰을 서버에서 해제
   * DELETE /api/v1/mobile/push-token/unregister
   * 해제 바디의 `token`은 등록 시와 동일하게 `resolveBackendPushToken`을 사용한다.
   * 실패 시 reason 로그(토큰·JWT 원문 금지). false 반환 — 호출자가 가시화·흐름 지속을 결정한다.
   */
  async unregisterToken(): Promise<boolean> {
    let resolvedToken: string | null = null;
    const logFailure = (reason: string) => {
      console.warn('[NotificationService] unregisterToken', {
        outcome: 'failed',
        reason,
        token: resolvedToken ? maskPushTokenForLog(resolvedToken) : undefined,
      });
    };

    try {
      resolvedToken = await this.resolveBackendPushToken();
      if (!resolvedToken) {
        logFailure('push_token_unavailable');
        return false;
      }

      const { user } = useAuthStore.getState();
      const tenantId = resolveTenantIdForApi().trim();

      if (!user?.id || !tenantId) {
        logFailure('auth_or_tenant_missing');
        return false;
      }

      await apiPost(PUSH_API.UNREGISTER_TOKEN, {
        userId: user.id,
        tenantId,
        token: resolvedToken,
        platform: Platform.OS,
      });

      console.warn('[NotificationService] unregisterToken', {
        outcome: 'ok',
        token: maskPushTokenForLog(resolvedToken),
      });
      return true;
    } catch (err) {
      const reason = err instanceof Error ? err.message : 'unregister_api_error';
      logFailure(reason);
      return false;
    }
  },

  /**
   * 포그라운드 알림 수신 리스너 등록
   * 설정 확인 → on이면 인앱 토스트 표시
   */
  setupForegroundHandler(): Notifications.EventSubscription {
    return Notifications.addNotificationReceivedListener((notification) => {
      const { title, body, data } = notification.request.content;
      const typedData = data as Record<string, unknown> | null | undefined;

      // P0 디펜스: 수신자 불일치는 표시·invalidate 모두 차단(다른 사용자 알림 누수 방지).
      if (shouldDropForRecipientMismatch(typedData)) {
        return;
      }

      const type = typedData?.type as string | undefined;

      invalidateNotificationInbox();

      if (!type) {
        return;
      }

      const scenario = getScenarioByType(type);
      const { isEnabled } = useNotificationSettingsStore.getState();
      if (scenario) {
        if (!isEnabled(scenario.settingsCategory)) return;
      } else if (!isEnabled('system')) {
        return;
      }

      const activeScenario = scenario;

      showInAppToast({
        id: generateToastId(),
        title: stripHtmlToPlainText(title ?? activeScenario?.title ?? '알림'),
        body: stripHtmlToPlainText(body ?? ''),
        icon: activeScenario?.icon,
        onPress: () => {
          const role = useAuthStore.getState().role;
          if (!role) return;
          if (!data) return;
          if (scenario) {
            this.navigateToScreen(type, data as Record<string, unknown>);
          } else {
            navigateToSystemNotifications(role);
          }
        },
      });
    });
  },

  /**
   * 알림 탭 핸들러 (백그라운드/종료 → 앱 오픈 시)
   * data.type에 따라 라우팅 — 설정 off면 무시
   */
  setupResponseHandler(): Notifications.EventSubscription {
    return Notifications.addNotificationResponseReceivedListener((response) => {
      const { data } = response.notification.request.content;
      const typedData = data as Record<string, unknown> | null | undefined;

      // P0 디펜스: 수신자 불일치는 라우팅·invalidate 모두 차단.
      if (shouldDropForRecipientMismatch(typedData)) {
        return;
      }

      const type = typedData?.type as string | undefined;
      const role = useAuthStore.getState().role;

      invalidateNotificationInbox();

      if (!role) return;

      if (!type) {
        navigateToSystemNotifications(role);
        return;
      }

      const scenario = getScenarioByType(type);
      const { isEnabled } = useNotificationSettingsStore.getState();
      if (scenario) {
        if (!isEnabled(scenario.settingsCategory)) return;
      } else if (!isEnabled('system')) {
        return;
      }

      this.navigateToScreen(type, data as Record<string, unknown>);
    });
  },

  /**
   * 알림 type + data 기반 화면 이동
   * 미등록 type → 시스템 알림(알림 센터) 화면
   */
  navigateToScreen(type: string, data: Record<string, unknown>): void {
    const { role, user } = useAuthStore.getState();
    if (!role) return;

    const scenario = getScenarioByType(type);
    if (!scenario) {
      navigateToSystemNotifications(role);
      return;
    }

    const shellRole = toClientConsultantMessagingRole(user ?? role);
    const nav = resolvePushNavigationRoute(type, data, shellRole);
    if (!nav.ok) {
      navigateToSystemNotifications(role);
      return;
    }

    try {
      router.push(nav.route as Href);
    } catch {
      navigateToSystemNotifications(role);
    }
  },

  /**
   * 포그라운드 + 탭 핸들러 모두 등록
   * 루트 레이아웃에서 한 번 호출
   */
  setupAllHandlers(): {
    foreground: Notifications.EventSubscription;
    response: Notifications.EventSubscription;
  } {
    return {
      foreground: this.setupForegroundHandler(),
      response: this.setupResponseHandler(),
    };
  },

  /**
   * 알림 수신 리스너 등록 (하위 호환)
   */
  addForegroundListener(
    callback: (notification: Notifications.Notification) => void,
  ): Notifications.EventSubscription {
    return Notifications.addNotificationReceivedListener(callback);
  },

  /**
   * 알림 터치 리스너 등록 (하위 호환)
   */
  addResponseListener(
    callback: (response: Notifications.NotificationResponse) => void,
  ): Notifications.EventSubscription {
    return Notifications.addNotificationResponseReceivedListener(callback);
  },
};
