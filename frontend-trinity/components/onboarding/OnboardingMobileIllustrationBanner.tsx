"use client";

import { TRINITY_CONSTANTS } from "../../constants/trinity";
import OnboardingStepIllustration, {
  resolveIllustrationStep,
} from "./OnboardingStepIllustration";

interface OnboardingMobileIllustrationBannerProps {
  /** 내부 step 번호 */
  currentStep: number;
}

/** 768px 미만에서 단계 점 아래에 놓는 고정 높이 배너. 문서 흐름 안에 있어 입력을 가리지 않는다. */
export default function OnboardingMobileIllustrationBanner({
  currentStep,
}: OnboardingMobileIllustrationBannerProps) {
  const steps = TRINITY_CONSTANTS.ONBOARDING_STEPS_V2;
  const { STEP_LABEL } = TRINITY_CONSTANTS.ONBOARDING_V2.PANEL;
  const { displayStep, still } = resolveIllustrationStep(currentStep);
  const label = steps.find((s) => s.displayId === displayStep)?.label;

  return (
    <div
      className="onboarding-mobile-ill-banner"
      data-testid="onboarding-mobile-ill-banner"
      aria-hidden="true"
    >
      <div className="onboarding-mobile-ill-banner__copy">
        <div className="onboarding-mobile-ill-banner__step">
          {`${STEP_LABEL} ${displayStep} / ${steps.length}`}
        </div>
        <div className="onboarding-mobile-ill-banner__label">{label}</div>
      </div>
      <div className="onboarding-mobile-ill-banner__slot">
        <OnboardingStepIllustration displayStep={displayStep} theme="light" still={still} />
      </div>
    </div>
  );
}
