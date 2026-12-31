/**
 * 온보딩 화면(window + main 스크롤 컨테이너)을 상단으로 고정한다.
 * 환영→1단계처럼 setStep을 거치지 않는 전환에서도 배너가 화면 밖으로 밀리지 않게 한다.
 */
export function scrollOnboardingToTop(): void {
  if (typeof window === "undefined") {
    return;
  }

  window.scrollTo({ top: 0, left: 0, behavior: "auto" });

  const scrollingElement = document.scrollingElement;
  if (scrollingElement) {
    scrollingElement.scrollTop = 0;
  }

  document.documentElement.scrollTop = 0;
  document.body.scrollTop = 0;

  const main = document.querySelector<HTMLElement>("main.overflow-y-auto");
  if (main) {
    main.scrollTop = 0;
  }
}
