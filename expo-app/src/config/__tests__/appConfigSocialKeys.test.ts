/**
 * app.config — 카카오 네이티브 앱 키·네이버 Client ID 는 빌드 env 에서만 온다(코드 폴백 없음).
 *
 * @author MindGarden
 * @since 2026-12-11
 */
/* eslint-disable @typescript-eslint/no-require-imports */

type EvaluatedConfig = {
  plugins?: unknown[];
  extra?: Record<string, unknown>;
  ios?: { infoPlist?: Record<string, unknown> };
};

const ENV_KEYS = [
  'KAKAO_APP_KEY',
  'NAVER_CLIENT_ID',
  'EXPO_PUBLIC_NAVER_CLIENT_ID',
  'NAVER_CLIENT_SECRET',
  'EXPO_PUBLIC_NAVER_CLIENT_SECRET',
  'EAS_BUILD',
] as const;

function evaluate(): EvaluatedConfig {
  let cfg: EvaluatedConfig = {};
  jest.isolateModules(() => {
    const mod = require('../../../app.config') as {
      default: (ctx: { config: Record<string, unknown> }) => EvaluatedConfig;
    };
    cfg = mod.default({ config: {} });
  });
  return cfg;
}

function kakaoPluginKey(cfg: EvaluatedConfig): unknown {
  const entry = (cfg.plugins ?? []).find(
    (p) => Array.isArray(p) && p[0] === '@react-native-seoul/kakao-login',
  ) as [string, { kakaoAppKey?: unknown }] | undefined;
  return entry?.[1]?.kakaoAppKey;
}

describe('app.config 소셜 로그인 키 — env 전용', () => {
  const saved: Record<string, string | undefined> = {};
  let warn: jest.SpyInstance;

  beforeEach(() => {
    for (const key of ENV_KEYS) {
      saved[key] = process.env[key];
      delete process.env[key];
    }
    warn = jest.spyOn(console, 'warn').mockImplementation(() => undefined);
  });

  afterEach(() => {
    for (const key of ENV_KEYS) {
      if (saved[key] === undefined) delete process.env[key];
      else process.env[key] = saved[key];
    }
    warn.mockRestore();
  });

  test('env 가 없으면 키는 빈 값이고 누락 경고를 남긴다(하드코딩 폴백 없음)', () => {
    const cfg = evaluate();
    expect(cfg.extra?.kakaoNativeAppKey).toBe('');
    expect(cfg.extra?.naverClientId).toBe('');
    expect(kakaoPluginKey(cfg)).toBe('');
    expect(cfg.ios?.infoPlist?.KAKAO_APP_KEY).toBe('');
    expect(cfg.ios?.infoPlist?.NAVER_CLIENT_ID).toBe('');
    const warned = warn.mock.calls.map((c) => String(c[0])).join('\n');
    expect(warned).toContain('KAKAO_APP_KEY');
    expect(warned).toContain('NAVER_CLIENT_ID');
  });

  test('플레이스홀더는 키로 쓰지 않는다', () => {
    process.env.KAKAO_APP_KEY = 'KAKAO_APP_KEY_HERE';
    process.env.NAVER_CLIENT_ID = 'NAVER_CLIENT_ID_HERE';
    const cfg = evaluate();
    expect(cfg.extra?.kakaoNativeAppKey).toBe('');
    expect(cfg.extra?.naverClientId).toBe('');
  });

  test('env 값이 있으면 그 값을 그대로 쓴다', () => {
    process.env.KAKAO_APP_KEY = 'test-kakao-native-key';
    process.env.EXPO_PUBLIC_NAVER_CLIENT_ID = 'test-naver-client-id';
    const cfg = evaluate();
    expect(cfg.extra?.kakaoNativeAppKey).toBe('test-kakao-native-key');
    expect(kakaoPluginKey(cfg)).toBe('test-kakao-native-key');
    expect(cfg.extra?.naverClientId).toBe('test-naver-client-id');
    expect(cfg.ios?.infoPlist?.NAVER_CLIENT_ID).toBe('test-naver-client-id');
    const warned = warn.mock.calls.map((c) => String(c[0])).join('\n');
    expect(warned).not.toContain('소셜 로그인 키 env 누락');
  });
});
