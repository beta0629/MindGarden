import { act, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useLayoutEffect, useState } from "react";
import { scrollOnboardingToTop } from "../../utils/scrollOnboardingToTop";

jest.mock("../../utils/scrollOnboardingToTop", () => ({
  scrollOnboardingToTop: jest.fn(),
}));

/**
 * page.tsx handleWelcomeStart + useLayoutEffect([showWelcome]) 계약의 최소 재현.
 * 환영→1단계는 setStep을 거치지 않으므로 이 경로에서 scrollOnboardingToTop이 필수다.
 */
function WelcomeToStepProbe() {
  const [showWelcome, setShowWelcome] = useState(true);

  const handleWelcomeStart = () => {
    setShowWelcome(false);
    scrollOnboardingToTop();
  };

  useLayoutEffect(() => {
    if (showWelcome) {
      return;
    }
    scrollOnboardingToTop();
    const rafId = window.requestAnimationFrame(() => {
      scrollOnboardingToTop();
    });
    return () => window.cancelAnimationFrame(rafId);
  }, [showWelcome]);

  if (showWelcome) {
    return (
      <button type="button" onClick={handleWelcomeStart}>
        시작하기
      </button>
    );
  }

  return <div data-testid="step1">step1</div>;
}

describe("welcome → step1 scroll reset", () => {
  beforeEach(() => {
    jest.mocked(scrollOnboardingToTop).mockClear();
  });

  it("시작 클릭 시 scrollOnboardingToTop을 호출하고 step1을 표시한다", async () => {
    const user = userEvent.setup();
    render(<WelcomeToStepProbe />);

    await user.click(screen.getByRole("button", { name: /시작하기/ }));

    expect(screen.getByTestId("step1")).toBeInTheDocument();
    expect(scrollOnboardingToTop).toHaveBeenCalled();
  });

  it("showWelcome false 이후 rAF에서도 scrollOnboardingToTop을 재호출한다", async () => {
    jest.useFakeTimers();
    const user = userEvent.setup({ advanceTimers: jest.advanceTimersByTime });
    render(<WelcomeToStepProbe />);

    await user.click(screen.getByRole("button", { name: /시작하기/ }));
    const callsAfterClick = jest.mocked(scrollOnboardingToTop).mock.calls.length;

    await act(async () => {
      jest.runOnlyPendingTimers();
    });

    expect(jest.mocked(scrollOnboardingToTop).mock.calls.length).toBeGreaterThan(
      callsAfterClick
    );
    jest.useRealTimers();
  });
});
