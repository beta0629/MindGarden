/**
 * AuthService — 네이버 Client Secret 네이티브 전용 회귀 테스트.
 *
 * <p>JS 는 네이버 Client Secret 을 읽지 않고(`extra`·`EXPO_PUBLIC_*` 모두 무시), 빈 secret 으로
 * `NaverLogin.initialize` 를 호출해 네이티브(빌드 주입) 값을 쓰게 한다. 기존 네이버·카카오
 * 소셜 로그인 흐름(`/api/v1/auth/social-login` 페이로드)은 그대로 유지되는지 확인한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-11
 */

(globalThis as unknown as { __DEV__: boolean }).__DEV__ = false;

jest.mock('react-native', () => ({
  Platform: { OS: 'ios' },
  NativeModules: { RNNaverLogin: {}, RNKakaoLogins: {} },
}));

jest.mock('@react-native-seoul/kakao-login', () => ({
  __esModule: true,
  login: jest.fn(),
  logout: jest.fn().mockResolvedValue(undefined),
  getProfile: jest.fn(),
}));

jest.mock('@react-native-google-signin/google-signin', () => ({
  __esModule: true,
  GoogleSignin: {
    configure: jest.fn(),
    signIn: jest.fn(),
    getTokens: jest.fn(),
    hasPlayServices: jest.fn(),
    signOut: jest.fn(),
  },
  statusCodes: {
    SIGN_IN_CANCELLED: 'SIGN_IN_CANCELLED',
    IN_PROGRESS: 'IN_PROGRESS',
    PLAY_SERVICES_NOT_AVAILABLE: 'PLAY_SERVICES_NOT_AVAILABLE',
  },
  isSuccessResponse: jest.fn(),
  isCancelledResponse: jest.fn(),
  isErrorWithCode: jest.fn(),
}));

jest.mock('@react-native-seoul/naver-login', () => ({
  __esModule: true,
  default: {
    initialize: jest.fn(),
    login: jest.fn(),
    getProfile: jest.fn(),
    logout: jest.fn().mockResolvedValue(undefined),
  },
}));

jest.mock('expo-constants', () => ({
  __esModule: true,
  default: {
    expoConfig: {
      extra: {
        naverClientId: 'test-naver-client-id',
        /** 레거시 필드가 남아 있어도 JS 는 읽지 않아야 한다 */
        naverClientSecret: 'legacy-extra-secret-must-be-ignored',
      },
    },
  },
}));

jest.mock('@/api/auth/appleAuth', () => ({
  __esModule: true,
  postAppleLogin: jest.fn(),
  postAppleSendPhoneOtp: jest.fn(),
  postAppleVerifyPhoneOtp: jest.fn(),
}));

jest.mock('@/api/auth/oauthAuth', () => ({
  __esModule: true,
  postOAuthSendPhoneOtp: jest.fn(),
  postOAuthVerifyPhoneOtp: jest.fn(),
}));

jest.mock('@/services/auth/appleSignIn', () => ({
  __esModule: true,
  APPLE_SIGN_IN_CANCELLED: 'APPLE_SIGN_IN_CANCELLED',
  isAppleSignInAvailable: jest.fn().mockResolvedValue(true),
  isAppleSignInAvailableSync: jest.fn().mockReturnValue(true),
  performAppleNativeSignIn: jest.fn(),
}));

jest.mock('@/services/auth/googleSignIn', () => ({
  __esModule: true,
  signInWithGoogle: jest.fn(),
  signOutFromGoogle: jest.fn().mockResolvedValue(undefined),
}));

const unregisterTokenSpy = jest.fn().mockResolvedValue(true);
jest.mock('@/services/NotificationService', () => ({
  __esModule: true,
  NotificationService: {
    unregisterToken: (...args: unknown[]) => unregisterTokenSpy(...args),
  },
}));

jest.mock('@/components/organisms/InAppNotificationToast', () => ({
  __esModule: true,
  showInAppToast: jest.fn(),
}));

const apiPostMock = jest.fn().mockResolvedValue(undefined);
jest.mock('@/api/client', () => ({
  __esModule: true,
  apiPost: (...args: unknown[]) => apiPostMock(...args),
}));

jest.mock('@/lib/getMmkv', () => ({
  __esModule: true,
  isExpoGoApp: jest.fn().mockReturnValue(false),
  createZustandMmkvPersistStorage: jest.fn().mockReturnValue({
    getItem: jest.fn(),
    setItem: jest.fn(),
    removeItem: jest.fn(),
  }),
}));

jest.mock('expo-secure-store', () => ({
  __esModule: true,
  getItemAsync: jest.fn().mockResolvedValue(null),
  setItemAsync: jest.fn().mockResolvedValue(undefined),
  deleteItemAsync: jest.fn().mockResolvedValue(undefined),
}));

jest.mock('@/utils/sessionCookie', () => ({
  __esModule: true,
  setCachedJsessionId: jest.fn(),
  setJsessionId: jest.fn().mockResolvedValue(undefined),
  formatJsessionCookieHeader: jest.fn().mockReturnValue(null),
  hydrateJsessionCacheFromSecureStore: jest.fn().mockResolvedValue(undefined),
  peekCachedJsessionId: jest.fn().mockReturnValue(null),
  clearJsessionId: jest.fn().mockResolvedValue(undefined),
}));

const storeLogoutSpy = jest.fn().mockResolvedValue(undefined);
jest.mock('@/stores/useAuthStore', () => ({
  __esModule: true,
  useAuthStore: {
    getState: () => ({
      login: jest.fn().mockResolvedValue(undefined),
      logout: storeLogoutSpy,
      updateTokens: jest.fn().mockResolvedValue(undefined),
      refreshToken: null,
      accessToken: null,
    }),
  },
}));

jest.mock('@/stores/useTenantStore', () => ({
  __esModule: true,
  useTenantStore: {
    getState: () => ({ tenantId: 'tenant-a' }),
  },
}));

jest.mock('@/utils/syncTenantFromAccessToken', () => ({
  __esModule: true,
  syncTenantFromAccessToken: jest.fn(),
}));

process.env.EXPO_PUBLIC_NAVER_CLIENT_SECRET = 'legacy-public-env-secret-must-be-ignored';

import * as fs from 'fs';
import * as path from 'path';
import NaverLogin from '@react-native-seoul/naver-login';
import * as KakaoLogin from '@react-native-seoul/kakao-login';
import { AuthService } from '../AuthService';
import { AUTH_API } from '@/api/endpoints';

const naverSdk = NaverLogin as unknown as {
  initialize: jest.Mock;
  login: jest.Mock;
  getProfile: jest.Mock;
};
const kakaoSdk = KakaoLogin as unknown as { login: jest.Mock; getProfile: jest.Mock };

const PHONE_VERIFICATION_RESPONSE = (provider: string) => ({
  success: true,
  requiresOAuthPhoneVerification: true,
  phoneVerificationToken: `pvt-${provider}`,
  socialUserInfo: { email: 'u@example.com', nickname: 'nick', provider, socialId: 'sid' },
});

function mockNaverSuccess(): void {
  naverSdk.login.mockResolvedValueOnce({ successResponse: { accessToken: 'naver-at' } });
  naverSdk.getProfile.mockResolvedValueOnce({
    response: {
      id: 'naver-id-001',
      email: 'naver@example.com',
      nickname: 'naverNick',
      profile_image: 'https://img/n.png',
    },
  });
}

describe('AuthService — 네이버 Client Secret 네이티브 전용', () => {
  beforeEach(() => {
    naverSdk.initialize.mockClear();
    naverSdk.login.mockReset();
    naverSdk.getProfile.mockReset();
    kakaoSdk.login.mockReset();
    kakaoSdk.getProfile.mockReset();
    apiPostMock.mockReset();
    jest.spyOn(console, 'warn').mockImplementation(() => undefined);
  });

  afterEach(() => {
    jest.restoreAllMocks();
  });

  test('네이버 SDK 초기화는 Client ID 만 전달하고 consumerSecret 은 빈 값(네이티브 보관 값 사용)', async () => {
    mockNaverSuccess();
    apiPostMock.mockResolvedValueOnce(PHONE_VERIFICATION_RESPONSE('NAVER'));

    await AuthService.loginWithNaver();

    expect(naverSdk.initialize).toHaveBeenCalledTimes(1);
    const initConfig = naverSdk.initialize.mock.calls[0][0] as Record<string, unknown>;
    expect(initConfig).toEqual({
      appName: 'MindGardenMobileApp',
      consumerKey: 'test-naver-client-id',
      consumerSecret: '',
      serviceUrlSchemeIOS: 'naverMindGardenMobileApp',
    });
    expect(JSON.stringify(initConfig)).not.toContain('must-be-ignored');
  });

  test('네이버 로그인: 기존과 같이 SDK accessToken·프로필로 social-login 을 호출하고 결과를 매핑한다', async () => {
    mockNaverSuccess();
    apiPostMock.mockResolvedValueOnce(PHONE_VERIFICATION_RESPONSE('NAVER'));

    const result = await AuthService.loginWithNaver();

    expect(apiPostMock).toHaveBeenCalledWith(AUTH_API.SOCIAL_LOGIN, {
      provider: 'NAVER',
      accessToken: 'naver-at',
      userId: 'naver-id-001',
      email: 'naver@example.com',
      nickname: 'naverNick',
      profileImage: 'https://img/n.png',
    });
    expect(result.kind).toBe('requiresOAuthPhoneVerification');
    // 이미 초기화된 SDK 는 재초기화하지 않는다
    expect(naverSdk.initialize).not.toHaveBeenCalled();
  });

  test('네이버 로그인 취소는 기존 문구로 error 를 돌려주고 social-login 을 호출하지 않는다', async () => {
    naverSdk.login.mockResolvedValueOnce({
      failureResponse: { isCancel: true, message: 'cancel' },
    });

    const result = await AuthService.loginWithNaver();

    expect(result).toEqual({ kind: 'error', message: '네이버 로그인이 취소되었습니다.' });
    expect(apiPostMock).not.toHaveBeenCalled();
  });

  test('카카오 로그인 회귀: social-login 페이로드 유지', async () => {
    kakaoSdk.login.mockResolvedValueOnce({ accessToken: 'kakao-at' });
    kakaoSdk.getProfile.mockResolvedValueOnce({
      id: 12345,
      email: 'kakao@example.com',
      nickname: 'kakaoNick',
      profileImageUrl: 'https://img/k.png',
    });
    apiPostMock.mockResolvedValueOnce(PHONE_VERIFICATION_RESPONSE('KAKAO'));

    const result = await AuthService.loginWithKakao();

    expect(apiPostMock).toHaveBeenCalledWith(AUTH_API.SOCIAL_LOGIN, {
      provider: 'KAKAO',
      accessToken: 'kakao-at',
      userId: 12345,
      email: 'kakao@example.com',
      nickname: 'kakaoNick',
      profileImage: 'https://img/k.png',
    });
    expect(result.kind).toBe('requiresOAuthPhoneVerification');
  });

  test('앱 소스(src/·app/)에 네이버 Client Secret 읽기가 없다', () => {
    const root = path.resolve(__dirname, '../../..');
    const forbidden = ['EXPO_PUBLIC_NAVER_CLIENT_SECRET', 'naverClientSecret'];
    const offenders: string[] = [];
    const walk = (dir: string): void => {
      for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) {
          if (entry.name === '__tests__' || entry.name === 'node_modules') continue;
          walk(full);
        } else if (/\.(ts|tsx|js|jsx)$/.test(entry.name)) {
          const text = fs.readFileSync(full, 'utf8');
          if (forbidden.some((token) => text.includes(token))) offenders.push(full);
        }
      }
    };
    walk(path.join(root, 'src'));
    walk(path.join(root, 'app'));
    expect(offenders).toEqual([]);
  });
});
