"use client";

import { TRINITY_CONSTANTS } from "../../constants/trinity";
import { useOnboardingLayout } from "./OnboardingLayoutContext";
import OnboardingStepIllustration from "./OnboardingStepIllustration";

/**
 * 768px 미만: STEP n/6 + 단계명 + 104px 높이 배너(그림 슬롯 132×92).
 * 문서 흐름에 넣어 입력 필드를 가리지 않으며, 모바일 여백 축소로 첫 입력칸이 뷰포트 안에 남도록 함.
 */
export default function OnboardingMobileIllustrationBanner() {
  const { displayStep, totalDisplaySteps, panelMode, showStepIndicator } =
    useOnboardingLayout();

  if (panelMode !== "flow" || !showStepIndicator) {
    return null;
  }

  const stepMeta =
    TRINITY_CONSTANTS.ONBOARDING_STEPS_V2.find((s) => s.displayId === displayStep) ??
    TRINITY_CONSTANTS.ONBOARDING_STEPS_V2[0];
  const { PANEL } = TRINITY_CONSTANTS.ONBOARDING_V2;

  return (
    <div
      className="onboarding-mobile-ill-banner bg-slate-50 md:hidden"
      data-testid="onboarding-mobile-ill-banner"
      aria-hidden="true"
    >
      <div className="onboarding-mobile-ill-banner__copy">
        <div className="onboarding-mobile-ill-banner__step">
          {`${PANEL.STEP_LABEL} ${displayStep} / ${totalDisplaySteps}`}
        </div>
        <div className="onboarding-mobile-ill-banner__label">{stepMeta.label}</div>
      </div>
      <div className="onboarding-mobile-ill-banner__slot theme-light">
        <OnboardingStepIllustration
          displayStep={displayStep}
          theme="light"
          instanceId="mobile"
          className="onboarding-mobile-ill-banner__host"
        />
      </div>
    </div>
  );
}
