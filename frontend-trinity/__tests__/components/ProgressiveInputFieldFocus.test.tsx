import { act, render } from "@testing-library/react";
import ProgressiveInputField from "../../components/onboarding/ProgressiveInputField";

describe("ProgressiveInputField focus", () => {
  beforeEach(() => {
    jest.useFakeTimers();
  });

  afterEach(() => {
    jest.useRealTimers();
  });

  it("autoFocus 시 preventScroll: true 로 포커스한다", () => {
    const focus = jest.fn();
    HTMLElement.prototype.focus = focus;

    render(
      <ProgressiveInputField
        index={0}
        currentIndex={0}
        label="회사명"
        autoFocus
      >
        <input aria-label="회사명" />
      </ProgressiveInputField>
    );

    act(() => {
      jest.advanceTimersByTime(300);
    });

    expect(focus).toHaveBeenCalled();
    expect(focus.mock.calls[0][0]).toEqual({ preventScroll: true });
  });
});
