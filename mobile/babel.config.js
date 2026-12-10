/**
 * 빌드 시점 환경변수 인라인 (소스·Info.plist 에 평문 자격증명을 두지 않기 위함).
 * `process.env.<KEY>` 중 허용 목록의 키만 번들 변환 시 값으로 치환한다. 값이 없으면 빈 문자열.
 */
const INLINE_ENV_KEYS = ['NAVER_CLIENT_SECRET'];

function inlineBuildEnv({ types: t }) {
  return {
    name: 'inline-build-env',
    visitor: {
      MemberExpression(path) {
        if (!path.get('object').matchesPattern('process.env')) {
          return;
        }
        const { property, computed } = path.node;
        const name = computed
          ? t.isStringLiteral(property) && property.value
          : t.isIdentifier(property) && property.name;
        if (name && INLINE_ENV_KEYS.includes(name)) {
          path.replaceWith(t.stringLiteral(process.env[name] || ''));
        }
      },
    },
  };
}

module.exports = {
  presets: ['module:@react-native/babel-preset'],
  plugins: [
    inlineBuildEnv,
    'react-native-reanimated/plugin', // 애니메이션 플러그인 추가
  ],
};
