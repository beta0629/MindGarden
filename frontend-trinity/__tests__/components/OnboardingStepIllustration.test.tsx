import fs from "fs";
import path from "path";
import { StrictMode } from "react";
import { act, fireEvent, render, screen } from "@testing-library/react";
import OnboardingStepIllustration, {
  resolveIllustrationStep,
} from "../../components/onboarding/OnboardingStepIllustration";

const LONGEST_PLAY_MS = 780;
const PRICING_PLAY_MS = 260;
const ALL_STEPS = [1, 2, 3, 4, 5, 6];
const GREEN_HUE_MIN = 75;
const GREEN_HUE_MAX = 165;

const readStyle = (file: string) =>
  fs.readFileSync(path.join(process.cwd(), "styles", file), "utf8");
const css = readStyle("components/onboarding-step-illustration.css");

let motionListeners: Array<() => void> = [];
let reducedMotion = false;

function mockMatchMedia(reduced: boolean) {
  reducedMotion = reduced;
  motionListeners = [];
  Object.defineProperty(window, "matchMedia", {
    writable: true,
    configurable: true,
    value: jest.fn().mockImplementation((query: string) => ({
      get matches() {
        return reducedMotion && query.includes("prefers-reduced-motion");
      },
      media: query,
      addEventListener: (_: string, cb: () => void) => motionListeners.push(cb),
      removeEventListener: jest.fn(),
    })),
  });
}

function renderInFlow(step = 1) {
  const tree = (s: number) => (
    <>
      <OnboardingStepIllustration displayStep={s} />
      <main>
        <form>
          <input data-testid="field" />
          <button type="button" data-testid="button" />
        </form>
      </main>
      <input data-testid="outside" />
    </>
  );
  const view = render(tree(step));
  return { goTo: (s: number) => view.rerender(tree(s)), unmount: view.unmount };
}

const host = () => screen.getByTestId("onboarding-step-illustration");
const advance = (ms: number) => act(() => void jest.advanceTimersByTime(ms));

function expectStopped() {
  expect(host()).not.toHaveClass("is-playing");
  expect(host()).toHaveClass("is-static");
  expect(host().querySelectorAll("svg path, svg rect").length).toBeGreaterThan(0);
}

function hueOf(hex: string): number {
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255);
  const max = Math.max(r, g, b);
  const delta = max - Math.min(r, g, b);
  if (delta === 0) return -1;
  const raw = max === r ? ((g - b) / delta) % 6 : max === g ? (b - r) / delta + 2 : (r - g) / delta + 4;
  return (raw * 60 + 360) % 360;
}

describe("OnboardingStepIllustration", () => {
  beforeEach(() => {
    jest.useFakeTimers();
    mockMatchMedia(false);
  });

  afterEach(() => {
    jest.useRealTimers();
  });

  test("장식 요소로 숨기고 포커스를 받지 않는다", () => {
    renderInFlow();
    const svg = host().querySelector("svg");
    expect(host()).toHaveAttribute("aria-hidden", "true");
    expect(svg).toHaveAttribute("aria-hidden", "true");
    expect(svg).toHaveAttribute("focusable", "false");
    expect(host().querySelector("[tabindex]")).toBeNull();
  });

  test("첫 진입에 1회 재생하고 멈춘 뒤 다시 재생하지 않는다", () => {
    const { goTo } = renderInFlow();
    expect(host()).toHaveClass("is-playing");
    advance(LONGEST_PLAY_MS);
    expectStopped();
    goTo(1);
    advance(LONGEST_PLAY_MS * 3);
    expectStopped();
  });

  test("StrictMode에서도 첫 진입 재생이 유지된다", () => {
    render(
      <StrictMode>
        <OnboardingStepIllustration displayStep={1} />
      </StrictMode>
    );
    expect(host()).toHaveClass("is-playing");
  });

  test("앞으로 가면 새 단계를 재생하고, 뒤로 가면 끝 상태로 정지한다", () => {
    const { goTo } = renderInFlow();
    advance(LONGEST_PLAY_MS);
    goTo(2);
    expect(host()).toHaveAttribute("data-step", "2");
    expect(host()).toHaveClass("is-playing");
    goTo(1);
    expectStopped();
    goTo(2);
    expect(host()).toHaveClass("is-playing");
  });

  test("빠른 연속 이동에서 이전 타이머가 새 재생을 끊지 않는다", () => {
    const { goTo } = renderInFlow();
    advance(600);
    goTo(2);
    advance(300);
    expect(host()).toHaveClass("is-playing");
    advance(LONGEST_PLAY_MS);
    expectStopped();
  });

  test("요금제 단계는 260ms 안에 끝난다", () => {
    renderInFlow(4);
    advance(PRICING_PLAY_MS - 1);
    expect(host()).toHaveClass("is-playing");
    advance(1);
    expectStopped();
  });

  test.each([
    ["input", (el: HTMLElement) => fireEvent.input(el, { target: { value: "가" } })],
    ["compositionstart", (el: HTMLElement) => fireEvent.compositionStart(el)],
    ["compositionupdate", (el: HTMLElement) => fireEvent.compositionUpdate(el)],
  ])("%s 이벤트가 오면 즉시 끝 상태로 멈춘다", (_, fire) => {
    const { goTo } = renderInFlow();
    fire(screen.getByTestId("field"));
    expect(host()).toHaveClass("is-typing");
    expectStopped();
    goTo(1);
    expectStopped();
    goTo(2);
    expect(host()).toHaveClass("is-playing");
  });

  test("포커스·버튼 클릭·main 밖 입력은 재생을 멈추지 않는다", () => {
    renderInFlow();
    act(() => screen.getByTestId("field").focus());
    fireEvent.click(screen.getByTestId("button"));
    fireEvent.input(screen.getByTestId("outside"), { target: { value: "a" } });
    expect(host()).toHaveClass("is-playing");
  });

  test("reduced-motion이면 첫 렌더부터 끝 상태 그림을 보여 준다", () => {
    mockMatchMedia(true);
    const { goTo } = renderInFlow();
    expectStopped();
    goTo(2);
    expectStopped();
  });

  test("재생 중 reduced-motion이 켜지면 멈춘다", () => {
    renderInFlow();
    reducedMotion = true;
    act(() => motionListeners.forEach((cb) => cb()));
    expectStopped();
  });

  test("matchMedia가 없어도 그림을 그린다", () => {
    Object.defineProperty(window, "matchMedia", { writable: true, configurable: true, value: undefined });
    renderInFlow();
    advance(LONGEST_PLAY_MS);
    expectStopped();
  });

  test("범위를 벗어난 단계는 1단계 그림으로 대체한다", () => {
    renderInFlow(99);
    expect(host()).toHaveAttribute("data-step", "1");
  });

  test("숨김 결제 단계는 요금제 그림을 정지 상태로 보여 준다", () => {
    expect(resolveIllustrationStep(7)).toEqual({ displayStep: 2, still: false });
    expect(resolveIllustrationStep(5)).toEqual({ displayStep: 6, still: false });
    const payment = resolveIllustrationStep(4);
    expect(payment).toEqual({ displayStep: 4, still: true });
    render(<OnboardingStepIllustration {...payment} />);
    expectStopped();
  });

  test("언마운트하면 타이머와 입력 구독을 정리한다", () => {
    const remove = jest.spyOn(document, "removeEventListener");
    const { unmount } = renderInFlow();
    unmount();
    expect(jest.getTimerCount()).toBe(0);
    expect(remove).toHaveBeenCalledWith("input", expect.any(Function), true);
    remove.mockRestore();
  });
});

describe("일러스트 장면과 스타일", () => {
  test.each(ALL_STEPS)("%i단계 장면의 모든 클래스가 CSS에 정의되어 있다", (step) => {
    render(<OnboardingStepIllustration displayStep={step} />);
    const classes = new Set(
      Array.from(host().querySelectorAll("[class]")).map((el) => el.getAttribute("class"))
    );
    classes.forEach((name) => expect(css).toContain(`.${name} `));
    expect(host().innerHTML).not.toMatch(/#[0-9a-f]{3,8}\b|https?:|<text|<image/i);
  });

  test("키프레임은 transform·opacity만 쓰고 반복하지 않는다", () => {
    const frames = css.match(/@keyframes[\s\S]*?\n}/g) ?? [];
    expect(frames.length).toBeGreaterThan(0);
    const props = frames.join("").match(/[a-z-]+(?=:)/g) ?? [];
    props.forEach((prop) => expect(["opacity", "transform"]).toContain(prop));
    expect(css).not.toMatch(/infinite/);
  });

  test("정지 상태에서 원본 투명도를 덮어쓰지 않는다", () => {
    expect(css).not.toMatch(/opacity:\s*1\s*!important/);
  });

  test("색은 토큰만 쓰고 녹색 계열이 없다", () => {
    expect(css).not.toMatch(/#[0-9a-f]{3,8}\b|rgba?\(|hsla?\(/i);
    expect(css).not.toMatch(/green|success|teal|emerald|--cs-primary|--cs-blue-500|--color-primary/);
    const palette = readStyle("variables.css").match(/--trinity-ill-[a-z]+-\d+:\s*#[0-9a-f]{6}/gi) ?? [];
    expect(palette.length).toBeGreaterThan(0);
    palette.forEach((line) => {
      const hue = hueOf(line.slice(-7));
      expect(hue >= GREEN_HUE_MIN && hue <= GREEN_HUE_MAX).toBe(false);
    });
  });
});
