/**
 * StepTransition — 현재 단계는 진입 후 퇴장하지 않고, 초기 활성 마운트는 한 번에 그린다.
 */

import { act, render, screen } from "@testing-library/react";
import StepTransition from "../../components/onboarding/StepTransition";

describe("StepTransition", () => {
  beforeEach(() => {
    jest.useFakeTimers();
  });

  afterEach(() => {
    jest.useRealTimers();
  });

  it("처음 활성 상태로 마운트되면 진입 애니메이션 없이 현재 단계로 표시한다", () => {
    render(
      <StepTransition step={1} currentStep={1}>
        <div>step-one</div>
      </StepTransition>
    );

    const host = screen.getByText("step-one").parentElement;
    expect(host).toHaveAttribute("data-active", "true");
    expect(host).not.toHaveClass("trinity-step-transition--animating");
    expect(host).not.toHaveClass("trinity-step-transition--leaving");
  });

  it("진입 애니메이션이 끝나도 현재 단계에 leaving 클래스를 붙이지 않는다", () => {
    const { rerender } = render(
      <StepTransition step={2} currentStep={1}>
        <div>step-two</div>
      </StepTransition>
    );

    rerender(
      <StepTransition step={2} currentStep={2}>
        <div>step-two</div>
      </StepTransition>
    );

    const host = screen.getByText("step-two").parentElement;
    expect(host).toHaveClass("trinity-step-transition--animating");

    act(() => {
      jest.advanceTimersByTime(400);
    });

    expect(host).toHaveAttribute("data-active", "true");
    expect(host).not.toHaveClass("trinity-step-transition--animating");
    expect(host).not.toHaveClass("trinity-step-transition--leaving");
  });
});
