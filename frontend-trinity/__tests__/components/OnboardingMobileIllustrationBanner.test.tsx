import { useEffect } from "react";
import { render, screen } from "@testing-library/react";
import OnboardingContentShell from "../../components/onboarding/OnboardingContentShell";
import OnboardingSidePanel from "../../components/onboarding/OnboardingSidePanel";
import {
  OnboardingLayoutProvider,
  useOnboardingLayout,
  type OnboardingLayoutState,
} from "../../components/onboarding/OnboardingLayoutContext";
import { TRINITY_CONSTANTS } from "../../constants/trinity";

function PanelWithState({ state }: { state: Partial<OnboardingLayoutState> }) {
  const { setLayoutState } = useOnboardingLayout();
  useEffect(() => setLayoutState(state), [setLayoutState, state]);
  return <OnboardingSidePanel />;
}

const NETWORK_LABEL = TRINITY_CONSTANTS.ONBOARDING_V2.PANEL.NETWORK_ARIA;

describe("온보딩 일러스트 배치", () => {
  test("모바일 배너는 첫 렌더부터 단계 번호·이름·라이트 그림을 보여 준다", () => {
    render(<OnboardingContentShell currentStep={7}>form</OnboardingContentShell>);
    const banner = screen.getByTestId("onboarding-mobile-ill-banner");
    expect(banner).toHaveAttribute("aria-hidden", "true");
    expect(banner).toHaveTextContent("STEP 2 / 6");
    expect(banner).toHaveTextContent("사업자·약관");
    expect(screen.getByTestId("onboarding-step-illustration")).toHaveClass("theme-light");
    expect(banner.previousElementSibling).toContainElement(screen.getByRole("navigation"));
  });

  test("단계 표시가 없는 화면에는 배너를 넣지 않는다", () => {
    render(<OnboardingContentShell showStepper={false}>form</OnboardingContentShell>);
    expect(screen.queryByTestId("onboarding-mobile-ill-banner")).toBeNull();
  });

  test("환영 화면 패널은 기존 네트워크 그림을 유지한다", () => {
    render(
      <OnboardingLayoutProvider>
        <OnboardingSidePanel />
      </OnboardingLayoutProvider>
    );
    expect(screen.getByLabelText(NETWORK_LABEL)).toBeInTheDocument();
    expect(screen.queryByTestId("onboarding-step-illustration")).toBeNull();
  });

  test("입력 단계 패널은 다크 일러스트로 바뀐다", () => {
    render(
      <OnboardingLayoutProvider>
        <PanelWithState state={{ panelMode: "flow", showStepIndicator: true, displayStep: 3 }} />
      </OnboardingLayoutProvider>
    );
    const host = screen.getByTestId("onboarding-step-illustration");
    expect(host).toHaveClass("theme-dark");
    expect(host).toHaveAttribute("data-step", "3");
    expect(screen.queryByLabelText(NETWORK_LABEL)).toBeNull();
  });
});
