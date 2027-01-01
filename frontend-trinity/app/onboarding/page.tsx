/* eslint-disable @typescript-eslint/no-unused-vars */
/* eslint-disable @typescript-eslint/no-explicit-any */
/* eslint-disable react/forbid-dom-props */
/* eslint-disable no-magic-numbers */
"use client";

import { useEffect, useLayoutEffect, useState, useRef, type FormEvent, type MouseEvent } from "react";
import { useRouter } from "next/navigation";
import { COMPONENT_CSS } from "../../constants/css-variables";
import { TRINITY_CONSTANTS } from "../../constants/trinity";
import { useOnboarding } from "../../hooks/useOnboarding";
import { apiGet, getPublicOnboardingRequests, type OnboardingPublicStatus } from "../../utils/api";
import StepTransition from "../../components/onboarding/StepTransition";
import ErrorMessage from "../../components/onboarding/ErrorMessage";
import Step1BasicInfoProgressive from "../../components/onboarding/Step1BasicInfoProgressive";
import Step2BusinessType from "../../components/onboarding/Step2BusinessType";
import Step3PricingPlan from "../../components/onboarding/Step3PricingPlan";
import Step4Payment from "../../components/onboarding/Step4Payment";
import Step5Completion from "../../components/onboarding/Step5Completion";
import Step6DashboardSetup from "../../components/onboarding/Step6DashboardSetup";
import StepMerchantLegal from "../../components/onboarding/StepMerchantLegal";
import OnboardingCaptchaSection, {
  ONBOARDING_CAPTCHA_STATUS_ELEMENT_ID,
} from "../../components/onboarding/OnboardingCaptchaSection";
import OnboardingLogin from "../../components/onboarding/OnboardingLogin";
import OnboardingWelcome from "../../components/onboarding/OnboardingWelcome";
import OnboardingContentShell from "../../components/onboarding/OnboardingContentShell";
import { resolveIllustrationStep } from "../../components/onboarding/OnboardingStepIllustration";
import {
  resolveDisplayStep,
  useOnboardingLayout,
} from "../../components/onboarding/OnboardingLayoutContext";
import {
  BUSINESS_REGISTRATION_INVALID_MESSAGE,
  formatBusinessRegistrationNumber,
  isValidBusinessRegistrationNumber,
} from "../../utils/businessRegistrationNumber";
import { openingDateError, representativeNameError } from "../../utils/merchantLegalFields";
import { fetchPublicCapabilities, searchPublicAddresses } from "../../utils/krPublicDataApi";
import {
  canProceedOnboardingFinalSubmit,
  ONBOARDING_FINAL_SUBMIT_ACTION,
  ONBOARDING_NEXT_ACTION,
} from "../../utils/onboardingSubmitGuard";
import { scrollOnboardingToTop } from "../../utils/scrollOnboardingToTop";

function getStepHeader(step: number): { title: string; subtitle: string } {
  const headers = TRINITY_CONSTANTS.ONBOARDING_V2.STEP_HEADERS as Record<
    number,
    { title: string; subtitle: string }
  >;
  return (
    headers[step] ?? {
      title: TRINITY_CONSTANTS.ONBOARDING_V2.DEFAULT_TITLE,
      subtitle: TRINITY_CONSTANTS.ONBOARDING_V2.DEFAULT_SUBTITLE,
    }
  );
}

export default function OnboardingPage() {
  const router = useRouter();
  const dashboardStep = TRINITY_CONSTANTS.ONBOARDING_STEP.DASHBOARD_SETUP;
  const merchantLegalStep = TRINITY_CONSTANTS.ONBOARDING_STEP.MERCHANT_LEGAL;
  const [accessChecking, setAccessChecking] = useState(true);
  const [accessError, setAccessError] = useState<string | null>(null);
  const [isLoggedIn, setIsLoggedIn] = useState(false);
  const [showLogin, setShowLogin] = useState(false);
  const [showWelcome, setShowWelcome] = useState(true);
  const [existingRequests, setExistingRequests] = useState<OnboardingPublicStatus[]>([]);
  const [showExistingRequests, setShowExistingRequests] = useState(false);
  const [loadingExistingRequests, setLoadingExistingRequests] = useState(false);
  const prevStepRef = useRef<number>(1);
  const [transitionDirection, setTransitionDirection] = useState<"forward" | "backward">("forward");
  const [bizNumberError, setBizNumberError] = useState<string | null>(null);
  const [addressSearchEnabled, setAddressSearchEnabled] = useState(false);

  const {
    step,
    setStep: setStepInternal,
    loading,
    error,
    setError,
    formData,
    setFormData,
    pricingPlans,
    businessCategories,
    businessCategoryItems,
    selectedCategoryId,
    setSelectedCategoryId,
    paymentMethodVerified,
    paymentMethodVerifying,
    skipPaymentMethod,
    setSkipPaymentMethod,
    paymentOption,
    setPaymentOption,
    customerKey,
    phoneFormatError,
    setPhoneFormatError,
    phoneVerified,
    setPhoneVerified,
    phoneVerificationCode,
    setPhoneVerificationCode,
    phoneVerificationSending,
    phoneVerificationVerifying,
    phoneVerificationTimeLeft,
    setPhoneVerificationTimeLeft,
    phoneOtpSentMessage,
    resetPhoneVerification,
    resendCooldown,
    verificationAttempts,
    setVerificationAttempts,
    validateEmailFormat,
    loadPricingPlans,
    loadBusinessCategories,
    loadBusinessCategoryItems,
    loadRegionCodes,
    regionCodes,
    regionCodesLoading,
    regionCodesError,
    handleSubmit,
    sendPhoneVerificationCode,
    verifyPhoneCode,
    createPaymentMethod,
    subdomainDuplicateChecked,
    subdomainDuplicateChecking,
    subdomainDuplicateError,
    subdomainPreview,
    setSubdomainDuplicateChecked,
    setSubdomainDuplicateError,
    setSubdomainPreview,
    checkSubdomainDuplicate,
    captchaSiteKey,
    captchaConfigLoading,
    captchaRequired,
    captchaToken,
    setCaptchaToken,
  } = useOnboarding();

  const { setLayoutState } = useOnboardingLayout();
  const totalDisplaySteps = TRINITY_CONSTANTS.ONBOARDING_STEPS_V2.length;

  useEffect(() => {
    let cancelled = false;
    fetchPublicCapabilities()
      .then((caps) => {
        if (!cancelled) {
          setAddressSearchEnabled(Boolean(caps?.addressSearchEnabled));
        }
      })
      .catch(() => {
        if (!cancelled) {
          setAddressSearchEnabled(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    if (showWelcome) {
      setLayoutState({
        panelMode: "welcome",
        showStepIndicator: false,
        displayStep: 1,
        totalDisplaySteps,
      });
      return;
    }

    setLayoutState({
      panelMode: "flow",
      showStepIndicator: true,
      displayStep: resolveDisplayStep(step),
      illustration: resolveIllustrationStep(step),
      totalDisplaySteps,
    });
  }, [step, showWelcome, setLayoutState, totalDisplaySteps]);

  // 단계 변경 시 방향 감지 및 애니메이션 방향 설정
  const setStep = (newStep: number) => {
    if (newStep > prevStepRef.current) {
      setTransitionDirection("forward");
    } else if (newStep < prevStepRef.current) {
      setTransitionDirection("backward");
    }
    prevStepRef.current = newStep;
    setStepInternal(newStep);
    scrollOnboardingToTop();
  };

  // 요금제 정보 로드 (step 3 진입 시)
  useEffect(() => {
    if (step === 3 && pricingPlans.length === 0) {
      loadPricingPlans();
    }
  }, [step, pricingPlans.length, loadPricingPlans]);

  // 업종 카테고리 로드 (step 2 진입 시)
  // 무한 루프 방지: 한 번만 실행되도록 ref 사용
  const categoriesLoadedRef = useRef(false);
  useEffect(() => {
    // step 2가 아니면 초기화하고 리턴
    if (step !== 2) {
      categoriesLoadedRef.current = false;
      return;
    }
    
    // 이미 로드 시도했으면 실행하지 않음 (무한 루프 방지)
    if (categoriesLoadedRef.current) {
      return;
    }
    
    // 한 번만 실행
    categoriesLoadedRef.current = true;
    loadBusinessCategories();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [step, loadBusinessCategories]); // loadBusinessCategories는 useCallback으로 안정화됨

  // 선택된 카테고리의 아이템 로드
  // 무한 루프 방지: 한 번만 실행되도록 ref 사용
  const categoryItemsLoadedRef = useRef<string | null>(null);
  useEffect(() => {
    // selectedCategoryId가 없으면 초기화하고 리턴
    if (!selectedCategoryId) {
      categoryItemsLoadedRef.current = null;
      return;
    }
    
    // 이미 로드 시도했으면 실행하지 않음 (무한 루프 방지)
    if (categoryItemsLoadedRef.current === selectedCategoryId) {
      return;
    }
    
    // 한 번만 실행
    categoryItemsLoadedRef.current = selectedCategoryId;
    loadBusinessCategoryItems(selectedCategoryId);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedCategoryId]); // loadBusinessCategoryItems는 useCallback으로 안정화됨

  // 온보딩 접근 권한 확인 (로그인 상태 확인 - 선택사항)
  useEffect(() => {
    // 환영 화면에서는 API 호출하지 않음
    if (showWelcome) {
      setAccessChecking(false);
      setIsLoggedIn(false);
      setShowLogin(false);
      return;
    }

    const checkOnboardingAccess = async () => {
      try {
        // 현재 사용자 정보 조회 시도 (로그인된 경우에만 편의 기능 제공)
        // 표준화: /api/v1/ 경로 사용
        try {
          const response = await apiGet<{ success: boolean; data?: { tenantId?: string | null; email?: string } } | { tenantId?: string | null; email?: string }>('/api/v1/auth/current-user');
          
          // apiGet이 이미 ApiResponse의 data를 추출하므로, response는 직접 user 객체일 수 있음
          let user: { tenantId?: string | null; email?: string } | null = null;
          
          if (response && typeof response === 'object') {
            // ApiResponse 래퍼가 있는 경우
            if ('success' in response && 'data' in response && response.success && response.data) {
              user = response.data;
            } 
            // 직접 user 객체인 경우
            else if ('email' in response || 'tenantId' in response) {
              user = response as { tenantId?: string | null; email?: string };
            }
          }
          
          if (user) {
            setIsLoggedIn(true);
            setShowLogin(false);
            
            // 이미 로그인된 사용자는 이메일 정보를 자동으로 채움
            // React 경고 방지: 상태 업데이트를 다음 렌더링 사이클로 지연
            if (user.email) {
              const userEmail = user.email; // 타입 가드
              // setTimeout으로 상태 업데이트를 다음 이벤트 루프로 지연
              setTimeout(() => {
                setFormData(prev => ({
                  ...prev,
                  contactEmail: userEmail,
                }));
                
                // 진행 중인 온보딩 요청 조회 (레거시: 이메일 기준)
                loadExistingOnboardingRequests(userEmail);
              }, 0);
            }
          } else {
            // 로그인되지 않은 경우 - 로그인 옵션 제공
            setIsLoggedIn(false);
            // 환영 화면에서 로그인 옵션을 제공하도록 설정
            // setShowLogin(false); // 로그인 화면 표시하지 않음 (주석 처리)
          }
        } catch (err) {
          // 네트워크 오류 등 예상치 못한 오류만 catch
          // 400/401/403 오류는 api.ts에서 조용히 처리되어 여기까지 오지 않음
          // Connection failed는 네트워크 오류 (백엔드 미연결) - 조용히 처리
          setIsLoggedIn(false);
          setShowLogin(false); // 로그인 화면 표시하지 않음
        }
        
        setAccessChecking(false);
      } catch (err) {
        // 예상치 못한 오류도 무시하고 온보딩 진행 (에러 로그 출력 안 함)
        setAccessChecking(false);
        setIsLoggedIn(false);
        setShowLogin(false); // 로그인 화면 표시하지 않음
      }
    };

    checkOnboardingAccess();
  }, [router, setFormData, showWelcome]);

  // 진행 중인 온보딩 요청 조회
  const loadExistingOnboardingRequests = async (email: string) => {
    try {
      setLoadingExistingRequests(true);
      const requests = await getPublicOnboardingRequests(email);
      if (requests && requests.length > 0) {
        setExistingRequests(requests);
        setShowExistingRequests(true);
      } else {
        setExistingRequests([]);
        setShowExistingRequests(false);
      }
    } catch (err) {
      console.error('온보딩 요청 조회 실패:', err);
      setExistingRequests([]);
      setShowExistingRequests(false);
    } finally {
      setLoadingExistingRequests(false);
    }
  };

  // 기존 온보딩 요청 이어서 진행
  const handleContinueExistingRequest = (request: OnboardingPublicStatus) => {
    // 공개 조회 응답은 상태·기관명·신청일만 포함 (연락처·체크리스트는 서버가 반환하지 않음)
    setFormData(prev => ({
      ...prev,
      tenantName: request.tenantName || prev.tenantName,
    }));
    setShowExistingRequests(false);
    setStep(1); // 첫 단계로 이동
  };

  // 로그인 성공 핸들러
  const handleLoginSuccess = (user: any) => {
    setIsLoggedIn(true);
    setShowLogin(false);
    // 사용자 정보로 폼 채우기
    if (user.email) {
      const userEmail = user.email; // 타입 가드
      setFormData(prev => ({
        ...prev,
        contactEmail: userEmail
      }));
      // 진행 중인 온보딩 요청 조회
      loadExistingOnboardingRequests(userEmail);
    }
  };

  // 로그인 건너뛰기 핸들러
  const handleSkipLogin = () => {
    setShowLogin(false);
  };

  // 환영 화면 시작 버튼 핸들러
  // 환영 페이지가 뷰포트보다 길면(375×667 등) 시작 버튼 클릭 시 scrollY가 남아
  // 1단계 배너가 화면 밖으로 밀린다. setStep을 거치지 않으므로 여기서 직접 리셋한다.
  const handleWelcomeStart = () => {
    setShowWelcome(false);
    scrollOnboardingToTop();
  };

  // 클릭/스크롤 앵커링이 커밋·페인트 이후에도 스크롤을 남길 수 있어 레이아웃·rAF·short timeout에서 재고정
  useLayoutEffect(() => {
    if (showWelcome) {
      return;
    }
    scrollOnboardingToTop();
    const rafId = window.requestAnimationFrame(() => {
      scrollOnboardingToTop();
    });
    const t0 = window.setTimeout(() => scrollOnboardingToTop(), 0);
    const t1 = window.setTimeout(() => scrollOnboardingToTop(), 50);
    const t2 = window.setTimeout(() => scrollOnboardingToTop(), 320);
    return () => {
      window.cancelAnimationFrame(rafId);
      window.clearTimeout(t0);
      window.clearTimeout(t1);
      window.clearTimeout(t2);
    };
  }, [showWelcome]);

  // 접근 권한 확인 중이면 로딩 표시
  if (accessChecking) {
    return (
      <div className="trinity-onboarding-v2__loading">
        접근 권한 확인 중...
      </div>
    );
  }

  // 환영 화면 표시
  if (showWelcome) {
    return <OnboardingWelcome onStart={handleWelcomeStart} />;
  }

  // 기존 온보딩 요청 선택 화면 표시
  if (showExistingRequests && existingRequests.length > 0) {
    return (
      <OnboardingContentShell showStepper={false}>
        <div className={COMPONENT_CSS.ONBOARDING.FORM}>
          <h2 className="trinity-onboarding__title">진행 중인 온보딩</h2>
          <p className="trinity-onboarding__description">
            진행 중인 온보딩 요청이 있습니다. 이어서 진행하시겠습니까?
          </p>

          <div className="trinity-onboarding__existing-requests">
            {existingRequests.map((request) => (
              <div
                key={request.id}
                className="trinity-onboarding__request-card"
                onClick={() => handleContinueExistingRequest(request)}
              >
                <div className="trinity-onboarding__request-title">
                  {request.tenantName || "테넌트 이름 없음"}
                </div>
                <div className="trinity-onboarding__request-meta">
                  신청일:{" "}
                  {new Date(request.createdAt).toLocaleString("ko-KR", {
                    timeZone: "Asia/Seoul",
                    year: "numeric",
                    month: "2-digit",
                    day: "2-digit",
                    hour: "2-digit",
                    minute: "2-digit",
                  })}
                </div>
                <div className="trinity-onboarding__request-status">
                  상태: 대기 중
                </div>
              </div>
            ))}

            <button
              type="button"
              onClick={() => setShowExistingRequests(false)}
              className={`${COMPONENT_CSS.ONBOARDING.BUTTON_SECONDARY} trinity-onboarding__new-start-button`}
            >
              새로 시작하기
            </button>
          </div>
        </div>
      </OnboardingContentShell>
    );
  }

  // 로그인 화면 표시
  if (showLogin) {
    return (
      <OnboardingContentShell showStepper={false}>
        <div className={COMPONENT_CSS.ONBOARDING.FORM}>
          <OnboardingLogin
            onLoginSuccess={handleLoginSuccess}
            onSkipLogin={handleSkipLogin}
          />
        </div>
      </OnboardingContentShell>
    );
  }

  // 접근 권한 오류가 있으면 오류 메시지 표시
  if (accessError) {
    return (
      <OnboardingContentShell showStepper={false}>
        <div className={COMPONENT_CSS.ONBOARDING.FORM}>
          <ErrorMessage message={accessError} />
          <p className="trinity-onboarding__error-message">
            잠시 후 홈으로 이동합니다...
          </p>
        </div>
      </OnboardingContentShell>
    );
  }

  const stepHeader = getStepHeader(step);

  const isMerchantLegalComplete = (): boolean => {
    const biz = formData.businessRegistrationNumber?.trim() || "";
    if (!biz || !isValidBusinessRegistrationNumber(biz)) {
      return false;
    }
    return Boolean(
      formData.representativeName?.trim() &&
        !representativeNameError(formData.representativeName) &&
        !openingDateError(formData.openingDate || "") &&
        formData.businessLandline?.trim() &&
        formData.businessAddress?.trim()
    );
  };

  const goToPreviousStep = () => {
    if (step === merchantLegalStep) {
      setStep(TRINITY_CONSTANTS.ONBOARDING_STEP.BASIC_INFO);
      return;
    }
    if (step === TRINITY_CONSTANTS.ONBOARDING_STEP.BUSINESS_TYPE) {
      setStep(merchantLegalStep);
      return;
    }
    if (step === dashboardStep) {
      setStep(TRINITY_CONSTANTS.ONBOARDING_STEP.PRICING_PLAN);
      return;
    }
    setStep(step - 1);
  };

  const goToNextStep = () => {
    if (step === merchantLegalStep) {
      const biz = formData.businessRegistrationNumber?.trim() || "";
      if (!biz) {
        setBizNumberError(TRINITY_CONSTANTS.MERCHANT_LEGAL.ERROR_BIZ_REQUIRED);
        setError(TRINITY_CONSTANTS.MERCHANT_LEGAL.ERROR_BIZ_REQUIRED);
        return;
      }
      if (!isValidBusinessRegistrationNumber(biz)) {
        setBizNumberError(BUSINESS_REGISTRATION_INVALID_MESSAGE);
        setError(BUSINESS_REGISTRATION_INVALID_MESSAGE);
        return;
      }
      const repError = representativeNameError(formData.representativeName || "");
      if (repError) {
        setError(repError);
        return;
      }
      const openingError = openingDateError(formData.openingDate || "");
      if (openingError) {
        setError(openingError);
        return;
      }
      if (
        !formData.businessLandline?.trim() ||
        !formData.businessAddress?.trim()
      ) {
        setError(TRINITY_CONSTANTS.MERCHANT_LEGAL.ERROR_REQUIRED_FIELDS);
        return;
      }
      setFormData((prev) => ({
        ...prev,
        businessRegistrationNumber: formatBusinessRegistrationNumber(biz),
      }));
      setBizNumberError(null);
      setError(null);
      setStep(TRINITY_CONSTANTS.ONBOARDING_STEP.BUSINESS_TYPE);
      return;
    }
    if (step === TRINITY_CONSTANTS.ONBOARDING_STEP.BUSINESS_TYPE) {
      setStep(TRINITY_CONSTANTS.ONBOARDING_STEP.PRICING_PLAN);
      return;
    }
    if (step === TRINITY_CONSTANTS.ONBOARDING_STEP.PRICING_PLAN) {
      setStep(dashboardStep);
      return;
    }
  };

  const showNavButtons =
    step !== TRINITY_CONSTANTS.ONBOARDING_STEP.BASIC_INFO &&
    step !== TRINITY_CONSTANTS.ONBOARDING_STEP.COMPLETION &&
    (step < TRINITY_CONSTANTS.ONBOARDING_STEP.COMPLETION ||
      step === dashboardStep ||
      step === merchantLegalStep);

  return (
    <OnboardingContentShell
      currentStep={step}
      title={stepHeader.title}
      subtitle={stepHeader.subtitle}
    >
      <div className={COMPONENT_CSS.ONBOARDING.FORM}>
        <ErrorMessage message={error} />

        <form
          onSubmit={(e) => {
            // Enter/네이티브 submit은 최종 제출로 쓰지 않는다. 제출은 명시적 버튼 클릭만.
            e.preventDefault();
          }}
        >
            <StepTransition step={1} currentStep={step} direction={transitionDirection}>
              {step === 1 && (
                <Step1BasicInfoProgressive
                formData={formData}
                setFormData={setFormData}
                onStepComplete={() => setStep(merchantLegalStep)}
                phoneFormatError={phoneFormatError}
                phoneVerified={phoneVerified}
                phoneVerificationCode={phoneVerificationCode}
                phoneVerificationSending={phoneVerificationSending}
                phoneVerificationVerifying={phoneVerificationVerifying}
                phoneVerificationTimeLeft={phoneVerificationTimeLeft}
                resendCooldown={resendCooldown}
                phoneOtpSentMessage={phoneOtpSentMessage}
                setPhoneVerified={setPhoneVerified}
                setPhoneVerificationCode={setPhoneVerificationCode}
                setPhoneVerificationTimeLeft={setPhoneVerificationTimeLeft}
                setVerificationAttempts={setVerificationAttempts}
                sendPhoneVerificationCode={sendPhoneVerificationCode}
                verifyPhoneCode={verifyPhoneCode}
                resetPhoneVerification={resetPhoneVerification}
                validateEmailFormat={validateEmailFormat}
                setPhoneFormatError={setPhoneFormatError}
                subdomainDuplicateChecked={subdomainDuplicateChecked}
                subdomainDuplicateChecking={subdomainDuplicateChecking}
                subdomainDuplicateError={subdomainDuplicateError}
                subdomainPreview={subdomainPreview}
                setSubdomainDuplicateChecked={setSubdomainDuplicateChecked}
                setSubdomainDuplicateError={setSubdomainDuplicateError}
                setSubdomainPreview={setSubdomainPreview}
                checkSubdomainDuplicate={checkSubdomainDuplicate}
                setError={setError}
                regionCodes={regionCodes}
                regionCodesLoading={regionCodesLoading}
                regionCodesError={regionCodesError}
                loadRegionCodes={loadRegionCodes}
              />
              )}
            </StepTransition>

            <StepTransition step={merchantLegalStep} currentStep={step} direction={transitionDirection}>
              {step === merchantLegalStep && (
                <StepMerchantLegal
                  formData={formData}
                  setFormData={setFormData}
                  bizNumberError={bizNumberError}
                  setBizNumberError={setBizNumberError}
                  addressSearchEnabled={addressSearchEnabled}
                  onSearchAddress={searchPublicAddresses}
                />
              )}
            </StepTransition>

            <StepTransition step={2} currentStep={step} direction={transitionDirection}>
              {step === 2 && (
                <Step2BusinessType
                formData={formData}
                setFormData={setFormData}
                businessCategories={businessCategories}
                businessCategoryItems={businessCategoryItems}
                selectedCategoryId={selectedCategoryId}
                setSelectedCategoryId={setSelectedCategoryId}
                loading={loading}
                loadBusinessCategories={loadBusinessCategories}
              />
              )}
            </StepTransition>

            <StepTransition step={3} currentStep={step} direction={transitionDirection}>
              {step === 3 && (
                <Step3PricingPlan
                  formData={formData}
                  setFormData={setFormData}
                  pricingPlans={pricingPlans}
                  loading={loading}
                />
              )}
            </StepTransition>

            {/* Step 4는 일단 숨김 (추후 활성화 가능) */}
            <StepTransition step={4} currentStep={step} direction={transitionDirection}>
              {false && step === 4 && (
              <Step4Payment
                formData={formData}
                setFormData={setFormData}
                paymentOption={paymentOption}
                setPaymentOption={setPaymentOption}
                paymentMethodVerified={paymentMethodVerified}
                paymentMethodVerifying={paymentMethodVerifying}
                skipPaymentMethod={skipPaymentMethod}
                setSkipPaymentMethod={setSkipPaymentMethod}
                customerKey={customerKey}
                createPaymentMethod={createPaymentMethod}
                setError={setError}
              />
              )}
            </StepTransition>

            <StepTransition step={5} currentStep={step} direction={transitionDirection}>
              {step === 5 && (
                <Step5Completion formData={formData} />
              )}
            </StepTransition>

            <StepTransition step={6} currentStep={step} direction={transitionDirection}>
              {step === dashboardStep && (
                <Step6DashboardSetup
                  formData={formData}
                  setFormData={setFormData}
                  businessType={formData.businessType || ""}
                />
              )}
            </StepTransition>

            {step === dashboardStep ? (
              <OnboardingCaptchaSection
                siteKey={captchaSiteKey}
                configLoading={captchaConfigLoading}
                onTokenChange={setCaptchaToken}
              />
            ) : null}

            {/* Navigation Buttons - Step 1은 순차적 진행 컴포넌트 내부 버튼 사용 */}
            {showNavButtons && (
                <div className="trinity-progressive-fields__navigation">
                {step > 1 && (
                  <button
                    key={`onboarding-nav-prev-${step}`}
                    type="button"
                    onClick={goToPreviousStep}
                    className="trinity-progressive-fields__nav-button trinity-progressive-fields__nav-button--previous"
                  >
                    ← {TRINITY_CONSTANTS.MESSAGES.PREVIOUS}
                  </button>
                )}
                {step === dashboardStep ? (
                  <button
                    key="onboarding-nav-final-submit"
                    type="button"
                    data-onboarding-action={ONBOARDING_FINAL_SUBMIT_ACTION}
                    onClick={(event: MouseEvent<HTMLButtonElement>) => {
                      event.preventDefault();
                      event.stopPropagation();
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
                      void handleSubmit(event as unknown as FormEvent);
                    }}
                    className="trinity-progressive-fields__nav-button trinity-progressive-fields__nav-button--next"
                    aria-describedby={
                      captchaRequired && !captchaToken
                        ? ONBOARDING_CAPTCHA_STATUS_ELEMENT_ID
                        : undefined
                    }
                    disabled={
                      loading ||
                      captchaConfigLoading ||
                      (captchaRequired && !captchaToken)
                    }
                  >
                    {loading
                      ? TRINITY_CONSTANTS.MESSAGES.PROCESSING
                      : `${TRINITY_CONSTANTS.MESSAGES.SUBMIT} →`}
                  </button>
                ) : (
                  <button
                    key={`onboarding-nav-next-${step}`}
                    type="button"
                    data-onboarding-action={ONBOARDING_NEXT_ACTION}
                    onClick={() => {
                      if (
                        step === merchantLegalStep ||
                        step === TRINITY_CONSTANTS.ONBOARDING_STEP.BUSINESS_TYPE ||
                        step === TRINITY_CONSTANTS.ONBOARDING_STEP.PRICING_PLAN
                      ) {
                        goToNextStep();
                      }
                    }}
                    className="trinity-progressive-fields__nav-button trinity-progressive-fields__nav-button--next"
                    disabled={
                      loading ||
                      (step === merchantLegalStep && !isMerchantLegalComplete()) ||
                      (step === TRINITY_CONSTANTS.ONBOARDING_STEP.BUSINESS_TYPE &&
                        !formData.businessType) ||
                      (step === TRINITY_CONSTANTS.ONBOARDING_STEP.PRICING_PLAN &&
                        !formData.planId)
                    }
                  >
                    {loading
                      ? TRINITY_CONSTANTS.MESSAGES.PROCESSING
                      : `${TRINITY_CONSTANTS.MESSAGES.NEXT} →`}
                  </button>
                )}
              </div>
            )}
          </form>
        </div>
    </OnboardingContentShell>
  );
}
