"use client";

import { useEffect, useState } from "react";
import { TRINITY_CONSTANTS } from "../../constants/trinity";
import { ONBOARDING_ILLUSTRATION_SCENES } from "./onboardingIllustrationScenes";

export type OnboardingIllustrationTheme = "dark" | "light";

export interface OnboardingStepIllustrationProps {
  displayStep: number;
  theme?: OnboardingIllustrationTheme;
  /** true면 재생 없이 끝 상태만 표시 (숨김 결제 단계) */
  still?: boolean;
}

type PlaybackState = "playing" | "done" | "typing" | "static";

interface Playback {
  step: number;
  state: PlaybackState;
}

const REDUCED_MOTION_QUERY = "(prefers-reduced-motion: reduce)";
const EDITABLE_SELECTOR =
  'main input, main textarea, main select, main [contenteditable]:not([contenteditable="false"])';
const VIEW_BOX = "0 0 440 340";
const FIRST_STEP = 1;

/** MOTION.md 단계별 총 재생 시간(ms). CSS 키프레임이 모두 끝난 뒤 정지 상태로 바꾼다. */
const PLAY_DURATION_MS: Record<number, number> = {
  1: 680,
  2: 720,
  3: 760,
  4: 260,
  5: 740,
  6: 780,
};

const STATE_CLASS: Record<PlaybackState, string> = {
  playing: "is-playing",
  done: "is-static",
  typing: "is-static is-typing",
  static: "is-static",
};

const THEME_CLASS: Record<OnboardingIllustrationTheme, string> = {
  dark: "theme-dark",
  light: "theme-light",
};

/** 숨김 결제 단계는 요금제 그림을 정지 상태로 보여 준다. */
export function resolveIllustrationStep(currentStep: number): {
  displayStep: number;
  still: boolean;
} {
  const still = currentStep === TRINITY_CONSTANTS.ONBOARDING_STEP.PAYMENT_METHOD;
  const stepKey = still ? TRINITY_CONSTANTS.ONBOARDING_STEP.PRICING_PLAN : currentStep;
  const match = TRINITY_CONSTANTS.ONBOARDING_STEPS_V2.find((s) => s.stepKey === stepKey);
  return { displayStep: match?.displayId ?? FIRST_STEP, still };
}

function getReducedMotionQuery(): MediaQueryList | null {
  if (typeof window === "undefined" || typeof window.matchMedia !== "function") {
    return null;
  }
  return window.matchMedia(REDUCED_MOTION_QUERY);
}

function isEditableTarget(target: EventTarget | null): boolean {
  return target instanceof Element && target.matches(EDITABLE_SELECTOR);
}

function entryState(canPlay: boolean): PlaybackState {
  return canPlay && !getReducedMotionQuery()?.matches ? "playing" : "static";
}

/**
 * 입점 온보딩 단계별 모션 일러스트 (v2).
 * 앞으로 진입할 때 1회만 재생하고, 그 밖에는 끝 상태 그림을 정지해 보여 준다.
 */
export default function OnboardingStepIllustration({
  displayStep,
  theme = "dark",
  still = false,
}: OnboardingStepIllustrationProps) {
  const step = ONBOARDING_ILLUSTRATION_SCENES[displayStep] ? displayStep : FIRST_STEP;
  const Scene = ONBOARDING_ILLUSTRATION_SCENES[step];

  const [playback, setPlayback] = useState<Playback>(() => ({
    step,
    state: entryState(!still),
  }));

  // 첫 페인트 전에 재생 여부를 정해 끝 그림이 먼저 번쩍이지 않게 한다.
  if (playback.step !== step) {
    setPlayback({ step, state: entryState(step > playback.step && !still) });
  } else if (still && playback.state === "playing") {
    setPlayback({ step, state: "static" });
  }

  const isPlaying = playback.step === step && playback.state === "playing";

  useEffect(() => {
    if (!isPlaying) {
      return undefined;
    }
    const stop = (state: PlaybackState) =>
      setPlayback((prev) =>
        prev.step === step && prev.state === "playing" ? { step, state } : prev
      );

    const timer = window.setTimeout(() => stop("done"), PLAY_DURATION_MS[step]);
    const onInput = (event: Event) => {
      if (isEditableTarget(event.target)) {
        stop("typing");
      }
    };
    const onMotionPreferenceChange = () => {
      if (getReducedMotionQuery()?.matches) {
        stop("static");
      }
    };
    const media = getReducedMotionQuery();

    document.addEventListener("input", onInput, true);
    document.addEventListener("compositionstart", onInput, true);
    document.addEventListener("compositionupdate", onInput, true);
    media?.addEventListener?.("change", onMotionPreferenceChange);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener("input", onInput, true);
      document.removeEventListener("compositionstart", onInput, true);
      document.removeEventListener("compositionupdate", onInput, true);
      media?.removeEventListener?.("change", onMotionPreferenceChange);
    };
  }, [isPlaying, step]);

  return (
    <div
      className={`ill-host ${THEME_CLASS[theme]} ${STATE_CLASS[playback.state]}`}
      data-step={step}
      data-testid="onboarding-step-illustration"
      aria-hidden="true"
    >
      <svg key={step} viewBox={VIEW_BOX} fill="none" aria-hidden="true" focusable="false">
        <Scene />
      </svg>
    </div>
  );
}
