/**
 * 레거시 mobile/ 앱 — 네이버 Client Secret 네이티브 전용 회귀 테스트.
 *
 * - JS 는 빈 consumerSecret 으로 NaverLogin.initialize 를 호출한다(네이티브 빌드 주입 값 사용).
 * - babel 인라인·environments.js 경로로 NAVER_CLIENT_SECRET 이 JS 에 들어가지 않는다.
 * - 네이버·카카오 social-login 페이로드와 세션 저장 흐름은 그대로다.
 *
 * @since 2026-12-11
 */
const fs = require('fs');
const path = require('path');

jest.mock('react-native', () => ({
  Platform: { OS: 'ios' },
  Linking: { openURL: jest.fn() },
}));
jest.mock('@react-native-async-storage/async-storage', () => ({
  __esModule: true,
  default: { getItem: jest.fn(), setItem: jest.fn(), removeItem: jest.fn() },
}));
jest.mock('../src/api/client', () => ({ apiGet: jest.fn(), apiPost: jest.fn() }));
jest.mock('../src/services/SessionManager', () => ({
  __esModule: true,
  default: {
    setSession: jest.fn().mockResolvedValue(undefined),
    getState: jest.fn(() => ({ sessionId: null })),
  },
}));
jest.mock('@react-native-seoul/kakao-login', () => ({
  login: jest.fn(),
  getProfile: jest.fn(),
  logout: jest.fn(),
  unlink: jest.fn(),
}));
jest.mock('@react-native-seoul/naver-login', () => ({
  __esModule: true,
  default: { initialize: jest.fn(), login: jest.fn(), getProfile: jest.fn(), logout: jest.fn() },
}));

const SENTINEL = 'SENTINEL_NAVER_SECRET_TEST_ONLY';
process.env.NAVER_CLIENT_SECRET = SENTINEL;

const NaverLogin = require('@react-native-seoul/naver-login').default;
const kakao = require('@react-native-seoul/kakao-login');
const { apiPost } = require('../src/api/client');
const SessionManager = require('../src/services/SessionManager').default;
const { AUTH_API } = require('../src/api/endpoints');
const {
  initializeNaverSDK,
  naverLogin,
  kakaoLogin,
  NAVER_NATIVE_HELD_CONSUMER_SECRET,
} = require('../src/utils/socialLogin');
const { getNaverLoginConfig } = require('../src/config/environments');

const okResponse = provider => ({
  success: true,
  user: { id: 1, provider },
  accessToken: 'jwt-at',
  refreshToken: 'jwt-rt',
  sessionId: 'sid-1',
});

beforeEach(() => {
  jest.spyOn(console, 'log').mockImplementation(() => undefined);
  jest.spyOn(console, 'warn').mockImplementation(() => undefined);
  jest.spyOn(console, 'error').mockImplementation(() => undefined);
  apiPost.mockReset();
  SessionManager.setSession.mockClear();
});

afterEach(() => {
  jest.restoreAllMocks();
});

test('네이버 SDK 초기화: Client ID 만 전달, consumerSecret 은 빈 값(네이티브 보관 값 사용)', async () => {
  await initializeNaverSDK();

  expect(NAVER_NATIVE_HELD_CONSUMER_SECRET).toBe('');
  expect(NaverLogin.initialize).toHaveBeenCalledTimes(1);
  const cfg = NaverLogin.initialize.mock.calls[0][0];
  expect(cfg).toEqual({
    appName: 'MindGardenMobileApp',
    consumerKey: getNaverLoginConfig().CLIENT_ID,
    consumerSecret: '',
    serviceUrlSchemeIOS: 'naverMindGardenMobileApp',
  });
  expect(JSON.stringify(cfg)).not.toContain(SENTINEL);
  expect(JSON.stringify(getNaverLoginConfig())).not.toContain(SENTINEL);
  expect(getNaverLoginConfig().CLIENT_SECRET).toBeUndefined();
});

test('네이버 로그인: SDK accessToken·프로필로 social-login 호출, 세션 저장 유지', async () => {
  NaverLogin.login.mockResolvedValueOnce({
    isSuccess: true,
    successResponse: { accessToken: 'naver-access-token-1234567890' },
  });
  NaverLogin.getProfile.mockResolvedValueOnce({
    response: { id: 'nid-1', email: 'n@example.com', nickname: 'nick', profile_image: 'https://img/n.png' },
  });
  apiPost.mockResolvedValueOnce(okResponse('NAVER'));

  const result = await naverLogin();

  expect(apiPost).toHaveBeenCalledWith(AUTH_API.SOCIAL_LOGIN, {
    provider: 'NAVER',
    accessToken: 'naver-access-token-1234567890',
    userId: 'nid-1',
    email: 'n@example.com',
    nickname: 'nick',
    profileImage: 'https://img/n.png',
  });
  expect(result.success).toBe(true);
  expect(SessionManager.setSession).toHaveBeenCalledWith(
    expect.objectContaining({ accessToken: 'jwt-at', refreshToken: 'jwt-rt', sessionId: 'sid-1' }),
  );
  // 초기화는 한 번만
  expect(NaverLogin.initialize).toHaveBeenCalledTimes(1);
});

test('카카오 로그인 회귀: social-login 페이로드 유지', async () => {
  kakao.login.mockResolvedValueOnce({ accessToken: 'kakao-at' });
  kakao.getProfile.mockResolvedValueOnce({
    id: 123,
    email: 'k@example.com',
    nickname: 'knick',
    profileImageUrl: 'https://img/k.png',
  });
  apiPost.mockResolvedValueOnce(okResponse('KAKAO'));

  const result = await kakaoLogin();

  expect(apiPost).toHaveBeenCalledWith(AUTH_API.SOCIAL_LOGIN, {
    provider: 'KAKAO',
    accessToken: 'kakao-at',
    userId: 123,
    email: 'k@example.com',
    nickname: 'knick',
    profileImage: 'https://img/k.png',
  });
  expect(result.success).toBe(true);
});

test('JS 소스·babel 설정에 NAVER_CLIENT_SECRET 인라인 경로가 없다', () => {
  const root = path.resolve(__dirname, '..');
  const babel = fs.readFileSync(path.join(root, 'babel.config.js'), 'utf8');
  expect(babel).not.toContain('NAVER_CLIENT_SECRET');
  const offenders = [];
  const walk = dir => {
    for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, e.name);
      if (e.isDirectory()) {
        walk(full);
      } else if (/\.(js|jsx|ts|tsx)$/.test(e.name) && fs.readFileSync(full, 'utf8').includes('NAVER_CLIENT_SECRET')) {
        offenders.push(full);
      }
    }
  };
  walk(path.join(root, 'src'));
  expect(offenders).toEqual([]);
});
