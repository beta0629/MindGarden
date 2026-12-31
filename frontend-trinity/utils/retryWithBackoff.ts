/**
 * 제한된 횟수의 지수 백오프 재시도.
 * 온보딩 공개 API처럼 실패 시 무한 폴링을 막기 위해 사용한다.
 */

export interface RetryWithBackoffOptions {
  maxAttempts: number;
  baseDelayMs: number;
  sleep?: (ms: number) => Promise<void>;
}

const defaultSleep = (ms: number) => new Promise<void>((resolve) => {
  setTimeout(resolve, ms);
});

export async function retryWithBackoff<T>(
  operation: () => Promise<T>,
  options: RetryWithBackoffOptions
): Promise<T> {
  const { maxAttempts, baseDelayMs, sleep = defaultSleep } = options;
  if (maxAttempts < 1) {
    throw new Error('maxAttempts must be >= 1');
  }

  let lastError: unknown;
  for (let attempt = 0; attempt < maxAttempts; attempt += 1) {
    try {
      return await operation();
    } catch (error) {
      lastError = error;
      if (attempt < maxAttempts - 1) {
        const delayMs = baseDelayMs * (2 ** attempt);
        await sleep(delayMs);
      }
    }
  }
  throw lastError;
}
