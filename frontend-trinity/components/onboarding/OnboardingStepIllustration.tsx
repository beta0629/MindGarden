"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import {
  ONBOARDING_ILLUSTRATION_PLAY_MS,
  ONBOARDING_STEP_ILLUSTRATION_SVGS,
  uniquifySvgIds,
} from "./illustrationSvgMap";

export type OnboardingIllustrationTheme = "dark" | "light";

export interface OnboardingStepIllustrationProps {
  displayStep: number;
  theme?: OnboardingIllustrationTheme;
  /** 동일 페이지에 두 인스턴스(패널/모바일)가 있을 때 id 충돌 방지 */
  instanceId?: string;
  className?: string;
}

function prefersReducedMotion(): boolean {
  if (typeof window === "undefined" || typeof window.matchMedia !== "function") {
    return false;
  }
  return window.matchMedia("(prefers-reduced-motion: reduce)").matches;
}

function isEditableTarget(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) {
    return false;
  }
  if (target.isContentEditable) {
    return true;
  }
  const tag = target.tagName;
  return tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT";
}

/**
 * 입점 온보딩 단계별 모션 일러스트 (v2).
 * - 앞으로 진입 시 1회 재생 후 정지
 * - 이전 단계 복귀·reduced-motion·입력/IME 중에는 끝 상태 정지 이미지
 */
export default function OnboardingStepIllustration({
  displayStep,
  theme = "dark",
  instanceId = "desktop",
  className = "",
}: OnboardingStepIllustrationProps) {
  const maxDisplayStep = 6;
  const playEndBufferMs = 40;
  const fallbackPlayMs = 780;
  const clampedStep = Math.min(maxDisplayStep, Math.max(1, displayStep || 1));
  // 0으로 시작해 환영→1단계 첫 진입도 forward 1회 재생
  const prevStepRef = useRef<number>(0);
  const stoppedThisStepRef = useRef(false);
  const [isPlaying, setIsPlaying] = useState(false);
  const [isTyping, setIsTyping] = useState(false);
  const [holdStatic, setHoldStatic] = useState(false);
  const [reducedMotion, setReducedMotion] = useState(() => prefersReducedMotion());

  const svgHtml = useMemo(() => {
    const raw = ONBOARDING_STEP_ILLUSTRATION_SVGS[clampedStep] ?? ONBOARDING_STEP_ILLUSTRATION_SVGS[1];
    return uniquifySvgIds(raw, `${instanceId}-s${clampedStep}`);
  }, [clampedStep, instanceId]);

  useEffect(() => {
    const updateReduced = () => setReducedMotion(prefersReducedMotion());
    updateReduced();
    const media = window.matchMedia("(prefers-reduced-motion: reduce)");
    if (typeof media.addEventListener === "function") {
      media.addEventListener("change", updateReduced);
      return () => media.removeEventListener("change", updateReduced);
    }
    media.addListener(updateReduced);
    return () => media.removeListener(updateReduced);
  }, []);

  useEffect(() => {
    const prev = prevStepRef.current;
    const isForward = clampedStep > prev;
    prevStepRef.current = clampedStep;
    stoppedThisStepRef.current = false;
    setIsTyping(false);

    if (reducedMotion || !isForward) {
      setIsPlaying(false);
      setHoldStatic(true);
      return;
    }

    setHoldStatic(false);
    setIsPlaying(true);
    const playMs = ONBOARDING_ILLUSTRATION_PLAY_MS[clampedStep] ?? fallbackPlayMs;
    const timer = window.setTimeout(() => {
      setIsPlaying(false);
      setHoldStatic(true);
    }, playMs + playEndBufferMs);

    return () => window.clearTimeout(timer);
  }, [clampedStep, reducedMotion]);

  useEffect(() => {
    const main = document.querySelector("main");
    if (!main) {
      return;
    }

    const freezeToEnd = () => {
      if (stoppedThisStepRef.current) {
        return;
      }
      stoppedThisStepRef.current = true;
      setIsTyping(true);
      setIsPlaying(false);
    };

    const onInput = (event: Event) => {
      if (!isEditableTarget(event.target)) {
        return;
      }
      freezeToEnd();
    };

    const onCompositionStart = (event: Event) => {
      if (!isEditableTarget(event.target)) {
        return;
      }
      freezeToEnd();
    };

    main.addEventListener("input", onInput, true);
    main.addEventListener("compositionstart", onCompositionStart, true);
    return () => {
      main.removeEventListener("input", onInput, true);
      main.removeEventListener("compositionstart", onCompositionStart, true);
    };
  }, [clampedStep]);

  const hostClass = [
    "ill-host",
    theme === "light" ? "theme-light" : "",
    isPlaying && !isTyping && !reducedMotion ? "is-playing" : "",
    isTyping || reducedMotion || holdStatic ? "is-static" : "",
    isTyping ? "is-typing" : "",
    className,
  ]
    .filter(Boolean)
    .join(" ");

  return (
    <div
      className={hostClass}
      data-step={clampedStep}
      data-testid="onboarding-step-illustration"
      aria-hidden="true"
      dangerouslySetInnerHTML={{ __html: svgHtml }}
    />
  );
}
