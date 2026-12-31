/**
 * P0 회귀: 요금제(4표시/step3) 「다음」·Enter 시 createOnboardingRequest 미호출,
 * 대시보드(5표시/step6)에서 제출 버튼 명시 클릭 시에만 1회 호출.
 */
import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import {
  canProceedOnboardingFinalSubmit,
  ONBOARDING_FINAL_SUBMIT_ACTION,
  ONBOARDING_NEXT_ACTION,
} from "../../utils/onboardingSubmitGuard";
import { TRINITY_CONSTANTS } from "../../constants/trinity";
import { useState, type FormEvent, type MouseEvent } from "react";

const mockCreateOnboardingRequest = jest.fn();

function NavHarness({
  initialStep,
  onCreate,
}: {
  initialStep: number;
  onCreate: () => void;
}) {
  const [step, setStep] = useState(initialStep);
  const dashboardStep = TRINITY_CONSTANTS.ONBOARDING_STEP.DASHBOARD_SETUP;

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault();
    if (step !== dashboardStep) {
      return;
    }
    onCreate();
  };

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
      }}
      data-testid="onboarding-form"
    >
      <input aria-label="plan" defaultValue="plan-1" />
      {step === dashboardStep ? (
        <button
          key="onboarding-nav-final-submit"
          type="button"
          data-onboarding-action={ONBOARDING_FINAL_SUBMIT_ACTION}
          onClick={(event: MouseEvent<HTMLButtonElement>) => {
            event.preventDefault();
            if (step !== dashboardStep) {
              return;
            }
            if (
              event.currentTarget.getAttribute("data-onboarding-action") !==
              ONBOARDING_FINAL_SUBMIT_ACTION
            ) {
              return;
            }
            if (
              !canProceedOnboardingFinalSubmit({
                currentStep: step,
                submitterAction: event.currentTarget.getAttribute(
                  "data-onboarding-action"
                ),
                explicitSubmitClick: true,
              })
            ) {
              return;
            }
            handleSubmit(event as unknown as FormEvent);
          }}
        >
          {TRINITY_CONSTANTS.MESSAGES.SUBMIT} →
        </button>
      ) : (
        <button
          key={`onboarding-nav-next-${step}`}
          type="button"
          data-onboarding-action={ONBOARDING_NEXT_ACTION}
          onClick={() => setStep(dashboardStep)}
        >
          {TRINITY_CONSTANTS.MESSAGES.NEXT} →
        </button>
      )}
    </form>
  );
}

describe("onboardingSubmitGuard", () => {
  it("rejects Enter/native submit without explicit click", () => {
    expect(
      canProceedOnboardingFinalSubmit({
        currentStep: TRINITY_CONSTANTS.ONBOARDING_STEP.DASHBOARD_SETUP,
        submitterAction: ONBOARDING_FINAL_SUBMIT_ACTION,
        explicitSubmitClick: false,
      })
    ).toBe(false);
  });

  it("rejects next-step submitter even on dashboard step", () => {
    expect(
      canProceedOnboardingFinalSubmit({
        currentStep: TRINITY_CONSTANTS.ONBOARDING_STEP.DASHBOARD_SETUP,
        submitterAction: ONBOARDING_NEXT_ACTION,
        explicitSubmitClick: true,
      })
    ).toBe(false);
  });

  it("rejects pricing step even with final-submit action", () => {
    expect(
      canProceedOnboardingFinalSubmit({
        currentStep: TRINITY_CONSTANTS.ONBOARDING_STEP.PRICING_PLAN,
        submitterAction: ONBOARDING_FINAL_SUBMIT_ACTION,
        explicitSubmitClick: true,
      })
    ).toBe(false);
  });

  it("allows only dashboard + final-submit + explicit click", () => {
    expect(
      canProceedOnboardingFinalSubmit({
        currentStep: TRINITY_CONSTANTS.ONBOARDING_STEP.DASHBOARD_SETUP,
        submitterAction: ONBOARDING_FINAL_SUBMIT_ACTION,
        explicitSubmitClick: true,
      })
    ).toBe(true);
  });
});

describe("Onboarding nav submit regression harness", () => {
  beforeEach(() => {
    mockCreateOnboardingRequest.mockClear();
  });

  it("4→5 다음 클릭 시 createOnboardingRequest를 호출하지 않는다", async () => {
    render(
      <NavHarness
        initialStep={TRINITY_CONSTANTS.ONBOARDING_STEP.PRICING_PLAN}
        onCreate={mockCreateOnboardingRequest}
      />
    );

    const next = screen.getByRole("button", {
      name: `${TRINITY_CONSTANTS.MESSAGES.NEXT} →`,
    });
    expect(next).toHaveAttribute("data-onboarding-action", ONBOARDING_NEXT_ACTION);
    expect(next).toHaveAttribute("type", "button");

    await act(async () => {
      fireEvent.click(next);
    });

    await waitFor(() => {
      expect(
        screen.getByRole("button", {
          name: `${TRINITY_CONSTANTS.MESSAGES.SUBMIT} →`,
        })
      ).toBeInTheDocument();
    });

    expect(mockCreateOnboardingRequest).not.toHaveBeenCalled();
  });

  it("요금제 단계에서 Enter(form submit) 해도 createOnboardingRequest를 호출하지 않는다", async () => {
    render(
      <NavHarness
        initialStep={TRINITY_CONSTANTS.ONBOARDING_STEP.PRICING_PLAN}
        onCreate={mockCreateOnboardingRequest}
      />
    );

    const form = screen.getByTestId("onboarding-form");
    await act(async () => {
      fireEvent.submit(form);
    });

    expect(mockCreateOnboardingRequest).not.toHaveBeenCalled();
    expect(
      screen.getByRole("button", {
        name: `${TRINITY_CONSTANTS.MESSAGES.NEXT} →`,
      })
    ).toBeInTheDocument();
  });

  it("대시보드 단계에서 제출 버튼을 명시 클릭하면 1회 호출한다", async () => {
    render(
      <NavHarness
        initialStep={TRINITY_CONSTANTS.ONBOARDING_STEP.DASHBOARD_SETUP}
        onCreate={mockCreateOnboardingRequest}
      />
    );

    const submit = screen.getByRole("button", {
      name: `${TRINITY_CONSTANTS.MESSAGES.SUBMIT} →`,
    });
    expect(submit).toHaveAttribute("type", "button");
    expect(submit).toHaveAttribute(
      "data-onboarding-action",
      ONBOARDING_FINAL_SUBMIT_ACTION
    );

    await act(async () => {
      fireEvent.click(submit);
    });

    expect(mockCreateOnboardingRequest).toHaveBeenCalledTimes(1);

    await act(async () => {
      fireEvent.submit(screen.getByTestId("onboarding-form"));
    });
    expect(mockCreateOnboardingRequest).toHaveBeenCalledTimes(1);
  });

  it("다음/제출 버튼은 서로 다른 요소·action으로 분리된다", async () => {
    render(
      <NavHarness
        initialStep={TRINITY_CONSTANTS.ONBOARDING_STEP.PRICING_PLAN}
        onCreate={mockCreateOnboardingRequest}
      />
    );
    const next = screen.getByRole("button", {
      name: `${TRINITY_CONSTANTS.MESSAGES.NEXT} →`,
    });
    expect(next).toHaveAttribute("data-onboarding-action", ONBOARDING_NEXT_ACTION);

    await act(async () => {
      fireEvent.click(next);
    });

    const submit = await screen.findByRole("button", {
      name: `${TRINITY_CONSTANTS.MESSAGES.SUBMIT} →`,
    });
    expect(submit).toHaveAttribute(
      "data-onboarding-action",
      ONBOARDING_FINAL_SUBMIT_ACTION
    );
    expect(submit).not.toBe(next);
    expect(mockCreateOnboardingRequest).not.toHaveBeenCalled();
  });
});
