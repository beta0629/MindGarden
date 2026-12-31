/**
 * retryWithBackoff — 최대 시도 횟수·백오프 지연 검증
 */

import { retryWithBackoff } from '../../utils/retryWithBackoff';

describe('retryWithBackoff', () => {
  it('succeeds on first attempt without sleeping', async () => {
    const sleep = jest.fn(async () => undefined);
    const operation = jest.fn(async () => 'ok');

    await expect(
      retryWithBackoff(operation, { maxAttempts: 3, baseDelayMs: 1000, sleep })
    ).resolves.toBe('ok');

    expect(operation).toHaveBeenCalledTimes(1);
    expect(sleep).not.toHaveBeenCalled();
  });

  it('retries with exponential backoff and then succeeds', async () => {
    const sleep = jest.fn(async () => undefined);
    const operation = jest
      .fn()
      .mockRejectedValueOnce(new Error('fail-1'))
      .mockRejectedValueOnce(new Error('fail-2'))
      .mockResolvedValueOnce('ok');

    await expect(
      retryWithBackoff(operation, { maxAttempts: 3, baseDelayMs: 1000, sleep })
    ).resolves.toBe('ok');

    expect(operation).toHaveBeenCalledTimes(3);
    expect(sleep).toHaveBeenCalledTimes(2);
    expect(sleep).toHaveBeenNthCalledWith(1, 1000);
    expect(sleep).toHaveBeenNthCalledWith(2, 2000);
  });

  it('stops after maxAttempts and throws the last error', async () => {
    const sleep = jest.fn(async () => undefined);
    const operation = jest.fn(async () => {
      throw new Error('always-fail');
    });

    await expect(
      retryWithBackoff(operation, { maxAttempts: 3, baseDelayMs: 500, sleep })
    ).rejects.toThrow('always-fail');

    expect(operation).toHaveBeenCalledTimes(3);
    expect(sleep).toHaveBeenCalledTimes(2);
    expect(sleep).toHaveBeenNthCalledWith(1, 500);
    expect(sleep).toHaveBeenNthCalledWith(2, 1000);
  });
});
