/**
 * @jest-environment jsdom
 */
import { act, fireEvent, render, screen } from "@testing-library/react";
import OnboardingStepIllustration from "../../components/onboarding/OnboardingStepIllustration";
import { uniquifySvgIds } from "../../components/onboarding/illustrationSvgMap";

function mockMatchMedia(reduced: boolean) {
  Object.defineProperty(window, "matchMedia", {
    writable: true,
    configurable: true,
    value: jest.fn().mockImplementation((query: string) => ({
      matches: reduced && query.includes("prefers-reduced-motion"),
      media: query,
      onchange: null,
      addListener: jest.fn(),
      removeListener: jest.fn(),
      addEventListener: jest.fn(),
      removeEventListener: jest.fn(),
      dispatchEvent: jest.fn(),
    })),
  });
}

describe("OnboardingStepIllustration", () => {
  beforeEach(() => {
    jest.useFakeTimers();
    mockMatchMedia(false);
    document.body.innerHTML = '<main><form><input data-testid="field" /></form></main>';
  });

  afterEach(() => {
    jest.useRealTimers();
    jest.clearAllMocks();
  });

  test("aria-hidden 이며 앞으로 진입 시 is-playing 후 정지", () => {
    const { rerender, container } = render(
      <OnboardingStepIllustration displayStep={1} instanceId="t1" />
    );
    const host = screen.getByTestId("onboarding-step-illustration");
    expect(host).toHaveAttribute("aria-hidden", "true");
    expect(host.className).toContain("is-playing");

    act(() => {
      jest.advanceTimersByTime(800);
    });
    expect(host.className).not.toContain("is-playing");

    rerender(<OnboardingStepIllustration displayStep={2} instanceId="t1" />);
    const host2 = screen.getByTestId("onboarding-step-illustration");
    expect(host2.className).toContain("is-playing");
    expect(host2.getAttribute("data-step")).toBe("2");

    // 이전 단계 복귀: 재생 없이 끝 상태
    rerender(<OnboardingStepIllustration displayStep={1} instanceId="t1" />);
    const hostBack = screen.getByTestId("onboarding-step-illustration");
    expect(hostBack.className).not.toContain("is-playing");
    expect(hostBack.className).toContain("is-static");
    expect(container.querySelector("svg")).toBeTruthy();
  });

  test("input 이벤트 시 즉시 끝 상태로 정지하고 같은 단계에서 재재생하지 않음", () => {
    render(<OnboardingStepIllustration displayStep={1} instanceId="t2" />);
    const host = screen.getByTestId("onboarding-step-illustration");
    expect(host.className).toContain("is-playing");

    const input = screen.getByTestId("field");
    fireEvent.input(input, { target: { value: "가" } });
    expect(host.className).toContain("is-typing");
    expect(host.className).not.toContain("is-playing");

    // 같은 단계 유지 — 재재생 없음
    act(() => {
      jest.advanceTimersByTime(100);
    });
    expect(host.className).not.toContain("is-playing");
  });

  test("compositionstart(IME)에서도 정지", () => {
    render(<OnboardingStepIllustration displayStep={1} instanceId="t3" />);
    const host = screen.getByTestId("onboarding-step-illustration");
    expect(host.className).toContain("is-playing");

    fireEvent.compositionStart(screen.getByTestId("field"));
    expect(host.className).toContain("is-typing");
    expect(host.className).not.toContain("is-playing");
  });

  test("prefers-reduced-motion이면 끝 상태 정지 이미지만 표시(그림 유지)", () => {
    mockMatchMedia(true);
    render(<OnboardingStepIllustration displayStep={1} instanceId="t4" />);
    const host = screen.getByTestId("onboarding-step-illustration");
    expect(host.className).not.toContain("is-playing");
    expect(host.className).toContain("is-static");
    expect(host.querySelector("svg")).toBeTruthy();
  });

  test("요금제(4) 단계는 짧은 play ms 후에도 정지", () => {
    const { rerender } = render(
      <OnboardingStepIllustration displayStep={1} instanceId="t5" />
    );
    act(() => {
      jest.advanceTimersByTime(800);
    });
    rerender(<OnboardingStepIllustration displayStep={4} instanceId="t5" />);
    const host = screen.getByTestId("onboarding-step-illustration");
    expect(host.className).toContain("is-playing");
    act(() => {
      jest.advanceTimersByTime(320);
    });
    expect(host.className).not.toContain("is-playing");
  });

  test("uniquifySvgIds가 symbol id와 href를 분리한다", () => {
    const src =
      '<svg><defs><symbol id="sym-planter"></symbol></defs><use href="#sym-planter"/></svg>';
    const out = uniquifySvgIds(src, "mobile-s1");
    expect(out).toContain('id="sym-planter-mobile-s1"');
    expect(out).toContain('href="#sym-planter-mobile-s1"');
  });
});
