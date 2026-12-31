import { TRINITY_CONSTANTS } from "../constants/trinity";

export const ONBOARDING_FINAL_SUBMIT_ACTION = "final-submit";
export const ONBOARDING_NEXT_ACTION = "next";

export interface OnboardingSubmitGuardInput {
  currentStep: number;
  submitterAction: string | null | undefined;
  /** true only when the final-submit button's click handler runs */
  explicitSubmitClick: boolean;
}

/**
 * 최종 신청 제출 허용 여부.
 * - 대시보드 설정 단계(stepKey 6)에서만
 * - 제출 버튼의 명시적 클릭일 때만
 * - submitter data-onboarding-action 이 final-submit 일 때만
 */
export function canProceedOnboardingFinalSubmit({
  currentStep,
  submitterAction,
  explicitSubmitClick,
}: OnboardingSubmitGuardInput): boolean {
  if (!explicitSubmitClick) {
    return false;
  }
  if (currentStep !== TRINITY_CONSTANTS.ONBOARDING_STEP.DASHBOARD_SETUP) {
    return false;
  }
  return submitterAction === ONBOARDING_FINAL_SUBMIT_ACTION;
}
