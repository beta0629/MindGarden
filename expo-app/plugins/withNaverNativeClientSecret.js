/**
 * Expo config plugin — 네이버 Client Secret 을 **네이티브 빌드 산출물에만** 주입한다.
 *
 * - Android: `res/values/strings.xml` 의 `naver_client_secret` (translatable=false)
 * - iOS: `Info.plist` 의 `NAVER_CLIENT_SECRET`
 *
 * 값은 prebuild(mod 실행) 시점의 빌드 env `NAVER_CLIENT_SECRET` 에서만 읽는다.
 * app.config 의 `extra`·`ios.infoPlist`·플러그인 props 에 값을 두지 않으므로
 * `expo config --type public`(앱 내장 manifest·EAS Update manifest)과 JS 번들에 포함되지 않는다.
 * JS 는 빈 secret 으로 `NaverLogin.initialize` 를 호출하고, 패치된
 * `@react-native-seoul/naver-login` 네이티브 모듈이 이 값을 읽는다(patches/ 참고).
 *
 * env 가 비어 있으면 아무것도 쓰지 않는다(값 폴백 없음 — fail closed).
 */
const { withInfoPlist, withStringsXml, AndroidConfig } = require('@expo/config-plugins');

/** 네이티브 패치와 공유하는 키 — 변경 시 patches/@react-native-seoul+naver-login+*.patch 와 함께 바꾼다. */
const NAVER_SECRET_ENV_KEY = 'NAVER_CLIENT_SECRET';
const ANDROID_STRING_RESOURCE_NAME = 'naver_client_secret';
const IOS_INFO_PLIST_KEY = 'NAVER_CLIENT_SECRET';
const PLACEHOLDER_VALUE = 'NAVER_CLIENT_SECRET_HERE';

function readNaverClientSecretFromBuildEnv(env = process.env) {
  const value = env[NAVER_SECRET_ENV_KEY]?.trim();
  if (!value || value === PLACEHOLDER_VALUE) {
    return '';
  }
  return value;
}

function applyAndroidStringResource(stringsXml, secret) {
  return AndroidConfig.Strings.setStringItem(
    [
      AndroidConfig.Resources.buildResourceItem({
        name: ANDROID_STRING_RESOURCE_NAME,
        value: secret,
        translatable: false,
      }),
    ],
    stringsXml,
  );
}

function applyIosInfoPlist(infoPlist, secret) {
  return { ...infoPlist, [IOS_INFO_PLIST_KEY]: secret };
}

function withNaverNativeClientSecret(config) {
  config = withStringsXml(config, (mod) => {
    const secret = readNaverClientSecretFromBuildEnv();
    if (secret) {
      mod.modResults = applyAndroidStringResource(mod.modResults, secret);
    }
    return mod;
  });
  config = withInfoPlist(config, (mod) => {
    const secret = readNaverClientSecretFromBuildEnv();
    if (secret) {
      mod.modResults = applyIosInfoPlist(mod.modResults, secret);
    }
    return mod;
  });
  return config;
}

module.exports = withNaverNativeClientSecret;
module.exports.readNaverClientSecretFromBuildEnv = readNaverClientSecretFromBuildEnv;
module.exports.applyAndroidStringResource = applyAndroidStringResource;
module.exports.applyIosInfoPlist = applyIosInfoPlist;
module.exports.ANDROID_STRING_RESOURCE_NAME = ANDROID_STRING_RESOURCE_NAME;
module.exports.IOS_INFO_PLIST_KEY = IOS_INFO_PLIST_KEY;
