/**
 * 네이버 Client Secret 네이티브 전용 주입 — config plugin·app.config 회귀.
 *
 * - prebuild mod 실행 시에만 빌드 env `NAVER_CLIENT_SECRET` 가 Android strings / iOS Info.plist 에 들어간다.
 * - app.config 평가 결과(= public config·`extra`, 앱 내장 manifest·EAS Update manifest)에는 secret 이 없다.
 *
 * @author MindGarden
 * @since 2026-12-11
 */
/* eslint-disable @typescript-eslint/no-require-imports */

type ModConfig = Record<string, unknown> & {
  mods: {
    android: { strings: (c: Record<string, unknown>) => Promise<{ modResults: unknown }> };
    ios: {
      infoPlist: (c: Record<string, unknown>) => Promise<{ modResults: Record<string, unknown> }>;
    };
  };
};

const plugin = require('../../../plugins/withNaverNativeClientSecret') as ((
  config: Record<string, unknown>,
) => ModConfig) & {
  readNaverClientSecretFromBuildEnv: (env: Record<string, string | undefined>) => string;
};

const DUMMY_BUILD_SECRET = 'dummy-build-only-secret-for-test';
const ENV_KEYS = [
  'NAVER_CLIENT_SECRET',
  'EXPO_PUBLIC_NAVER_CLIENT_SECRET',
  'EXPO_PUBLIC_NAVER_CLIENT_ID',
  'EAS_BUILD',
] as const;

describe('withNaverNativeClientSecret', () => {
  const saved: Record<string, string | undefined> = {};

  beforeEach(() => {
    for (const key of ENV_KEYS) saved[key] = process.env[key];
  });

  afterEach(() => {
    for (const key of ENV_KEYS) {
      if (saved[key] === undefined) delete process.env[key];
      else process.env[key] = saved[key];
    }
  });

  test('빈 값·플레이스홀더는 secret 으로 취급하지 않는다(fail closed)', () => {
    expect(plugin.readNaverClientSecretFromBuildEnv({})).toBe('');
    expect(plugin.readNaverClientSecretFromBuildEnv({ NAVER_CLIENT_SECRET: '  ' })).toBe('');
    expect(
      plugin.readNaverClientSecretFromBuildEnv({ NAVER_CLIENT_SECRET: 'NAVER_CLIENT_SECRET_HERE' }),
    ).toBe('');
    expect(plugin.readNaverClientSecretFromBuildEnv({ EXPO_PUBLIC_NAVER_CLIENT_SECRET: 'x' })).toBe(
      '',
    );
  });

  test('prebuild mod: Android strings / iOS Info.plist 에 빌드 env 값을 쓴다', async () => {
    process.env.NAVER_CLIENT_SECRET = DUMMY_BUILD_SECRET;
    const config = plugin({ name: 't', slug: 't' });

    const android = await config.mods.android.strings({
      ...config,
      modResults: { resources: {} },
      modRequest: { platform: 'android' },
    });
    expect(android.modResults).toEqual({
      resources: {
        string: [
          { $: { name: 'naver_client_secret', translatable: 'false' }, _: DUMMY_BUILD_SECRET },
        ],
      },
    });

    const ios = await config.mods.ios.infoPlist({
      ...config,
      modResults: { CFBundleName: 't' },
      modRequest: { platform: 'ios' },
    });
    expect(ios.modResults).toEqual({ CFBundleName: 't', NAVER_CLIENT_SECRET: DUMMY_BUILD_SECRET });
  });

  test('prebuild mod: env 가 없으면 네이티브 리소스를 건드리지 않는다', async () => {
    delete process.env.NAVER_CLIENT_SECRET;
    const config = plugin({ name: 't', slug: 't' });

    const android = await config.mods.android.strings({
      ...config,
      modResults: { resources: {} },
      modRequest: { platform: 'android' },
    });
    expect(android.modResults).toEqual({ resources: {} });

    const ios = await config.mods.ios.infoPlist({
      ...config,
      modResults: { CFBundleName: 't' },
      modRequest: { platform: 'ios' },
    });
    expect(ios.modResults).toEqual({ CFBundleName: 't' });
  });

  test('app.config 평가 결과(public config·extra)에 secret 이 없고 플러그인이 등록돼 있다', () => {
    process.env.NAVER_CLIENT_SECRET = DUMMY_BUILD_SECRET;
    process.env.EXPO_PUBLIC_NAVER_CLIENT_SECRET = DUMMY_BUILD_SECRET;
    process.env.EXPO_PUBLIC_NAVER_CLIENT_ID = 'test-naver-client-id';
    delete process.env.EAS_BUILD;
    jest.spyOn(console, 'warn').mockImplementation(() => undefined);

    let appConfig: { plugins?: unknown[]; extra?: Record<string, unknown> } = {};
    jest.isolateModules(() => {
      const mod = require('../../../app.config') as {
        default: (ctx: { config: Record<string, unknown> }) => typeof appConfig;
      };
      appConfig = mod.default({ config: {} });
    });

    const serialized = JSON.stringify(appConfig);
    expect(serialized).not.toContain(DUMMY_BUILD_SECRET);
    expect(serialized).not.toContain('naverClientSecret');
    expect(appConfig.extra?.naverClientId).toBe('test-naver-client-id');
    const pluginNames = (appConfig.plugins ?? []).map((entry) =>
      typeof entry === 'function' ? entry.name : null,
    );
    expect(pluginNames).toContain('withNaverNativeClientSecret');
  });
});
