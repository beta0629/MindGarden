/**
 * Jest stub for @portone/browser-sdk/v2 when the package is not in node_modules.
 *
 * @author CoreSolution
 * @since 2026-12-22
 */
function requestPayment() {
  return Promise.resolve({ paymentId: 'stub-payment' });
}

module.exports = {
  requestPayment,
  __esModule: true
};
