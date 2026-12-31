/**
 * @jest-environment jsdom
 */
import { render, screen } from "@testing-library/react";
import OnboardingMobileIllustrationBanner from "../../components/onboarding/OnboardingMobileIllustrationBanner";
import { OnboardingLayoutProvider } from "../../components/onboarding/OnboardingLayoutContext";
import { useEffect } from "react";
import { useOnboardingLayout } from "../../components/onboarding/OnboardingLayoutContext";

function FlowLayout({ children }: { children: React.ReactNode }) {
  const { setLayoutState } = useOnboardingLayout();
  useEffect(() => {
    setLayoutState({
      panelMode: "flow",
      showStepIndicator: true,
      displayStep: 1,
      totalDisplaySteps: 6,
    });
  }, [setLayoutState]);
  return <>{children}</>;
}

describe("OnboardingMobileIllustrationBanner", () => {
  beforeEach(() => {
    Object.defineProperty(window, "matchMedia", {
      writable: true,
      configurable: true,
      value: jest.fn().mockImplementation((query: string) => ({
        matches: false,
        media: query,
        onchange: null,
        addListener: jest.fn(),
        removeListener: jest.fn(),
        addEventListener: jest.fn(),
        removeEventListener: jest.fn(),
        dispatchEvent: jest.fn(),
      })),
    });
  });

  test("flow 모드에서 STEP 라벨과 일러스트 슬롯을 렌더한다", async () => {
    render(
      <OnboardingLayoutProvider>
        <FlowLayout>
          <OnboardingMobileIllustrationBanner />
        </FlowLayout>
      </OnboardingLayoutProvider>
    );

    const banner = await screen.findByTestId("onboarding-mobile-ill-banner");
    expect(banner).toBeInTheDocument();
    expect(banner).toHaveAttribute("aria-hidden", "true");
    expect(banner.textContent).toMatch(/STEP\s*1\s*\/\s*6/);
    expect(banner.textContent).toContain("기본 정보");
    expect(screen.getByTestId("onboarding-step-illustration")).toBeInTheDocument();
  });
});
