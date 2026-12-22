/**
 * Jest resolver for @portone/browser-sdk/v2.
 * 패키지가 있으면 실제 CJS 엔트리를 쓰고, 없을 때만 스위트 로드용 stub 을 쓴다.
 * guardrail findRelatedTests 가 node_modules 없이 관련 스위트를 끌어와도 로드되게 한다.
 *
 * @author CoreSolution
 * @since 2026-12-22
 */
const fs = require('fs');
const path = require('path');

const realV2Cjs = path.join(
  __dirname,
  '..',
  'node_modules',
  '@portone',
  'browser-sdk',
  'dist',
  'v2.cjs'
);

if (fs.existsSync(realV2Cjs)) {
  module.exports = require(realV2Cjs);
} else {
  module.exports = {
    __esModule: true,
    requestPayment: async () => ({})
  };
}
