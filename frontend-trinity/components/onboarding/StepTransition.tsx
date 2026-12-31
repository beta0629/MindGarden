"use client";

import { useEffect, useRef, useState, ReactNode } from "react";
import "../../styles/components/step-transition.css";

interface StepTransitionProps {
  children: ReactNode;
  step: number;
  currentStep: number;
  direction?: "forward" | "backward";
  className?: string;
}

const ENTER_MS = 400;
const EXIT_MS = 300;

/**
 * 단계 전환 애니메이션 컴포넌트
 * iOS/Android 설정 화면 스타일의 부드러운 전환 효과
 *
 * 현재 단계는 진입 애니메이션이 끝난 뒤 퇴장 애니메이션을 적용하지 않는다.
 * 환영 화면에서 처음 마운트되는 1단계는 이미 활성 상태이므로 진입 애니메이션을 건너뛴다.
 *
 * @author Trinity Team
 * @version 1.0.0
 * @since 2025-12-09
 */
export default function StepTransition({
  children,
  step,
  currentStep,
  direction = "forward",
  className = "",
}: StepTransitionProps) {
  const isActive = step === currentStep;
  const skipInitialEnterRef = useRef(isActive);
  const [isAnimating, setIsAnimating] = useState(false);
  const [isLeaving, setIsLeaving] = useState(false);
  const [display, setDisplay] = useState(isActive);

  useEffect(() => {
    if (isActive) {
      setDisplay(true);
      setIsLeaving(false);
      if (skipInitialEnterRef.current) {
        skipInitialEnterRef.current = false;
        setIsAnimating(false);
        return undefined;
      }
      setIsAnimating(true);
      const timer = setTimeout(() => {
        setIsAnimating(false);
      }, ENTER_MS);
      return () => clearTimeout(timer);
    }

    skipInitialEnterRef.current = false;
    if (!display) {
      setIsAnimating(false);
      setIsLeaving(false);
      return undefined;
    }

    setIsAnimating(false);
    setIsLeaving(true);
    const timer = setTimeout(() => {
      setDisplay(false);
      setIsLeaving(false);
    }, EXIT_MS);
    return () => clearTimeout(timer);
  }, [isActive, display]);

  if (!display && !isActive) {
    return null;
  }

  const animationClass = direction === "forward"
    ? "trinity-step-transition--slide-forward"
    : "trinity-step-transition--slide-backward";

  return (
    <div
      className={[
        "trinity-step-transition",
        animationClass,
        isAnimating ? "trinity-step-transition--animating" : "",
        isLeaving ? "trinity-step-transition--leaving" : "",
        className,
      ].filter(Boolean).join(" ")}
      data-step={step}
      data-current-step={currentStep}
      data-active={isActive ? "true" : "false"}
    >
      {children}
    </div>
  );
}
