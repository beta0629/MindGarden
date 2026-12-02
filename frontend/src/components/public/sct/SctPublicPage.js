/**
 * SCT 공개 응답 페이지 — /public/sct/:token
 * 흐름: 진입 → 본인확인용 동의 → 본인확인 → (보호자) → 동의 → 문항 → 제출확인 → 완료
 *
 * @author MindGarden
 * @since 2026-11-23
 */

import React, {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState
} from 'react';
import { useParams } from 'react-router-dom';
import MGButton from '../../common/MGButton';
import SafeText from '../../common/SafeText';
import { toDisplayString } from '../../../utils/safeDisplay';
import {
  confirmSctIdentityOtp,
  fetchSctPublicForm,
  fetchSctPublicMeta,
  resumeSctDeviceSession,
  saveSctConsent,
  saveSctDraft,
  sendSctIdentityOtp,
  submitSct,
  verifySctPublic
} from '../../../utils/sctApi';
import {
  clearSctPublicDraft
} from '../../../utils/sctPublicDraftStorage';
import {
  isSctLinkCancelledError,
  isSctLinkSessionExpiredError,
  isSctLinkUnusableError,
  isSctVerifyRequiredError,
  resolveSctPublicErrorMessage
} from '../../../utils/sctPublicVerifyError';
import useSctVisualViewport from '../../../hooks/useSctVisualViewport';
import useSctDraftAutosave, { SCT_SAVE_STATUS } from '../../../hooks/useSctDraftAutosave';
import {
  SCT_CHANNEL,
  SCT_CONSENT_TYPE,
  SCT_CSS,
  SCT_DEFAULTS,
  SCT_ERROR_CODE,
  SCT_FORM_TYPE,
  SCT_FORM_TYPE_LABEL,
  SCT_ITEMS_PER_PAGE,
  SCT_SIGNER_BAND,
  SCT_STATUS,
  SCT_TEST_ID,
  SCT_UI
} from '../../../constants/sctOnline';
import { resolveSctPartHeader } from '../../../constants/sctDomainGrouping';
import { parseSctHeaderFields } from '../../../utils/sctHeaderFields';
import SctThumbBar from './molecules/SctThumbBar';
import SctProgressTicks from './molecules/SctProgressTicks';
import SctQuestionItem from './molecules/SctQuestionItem';
import SctPublicLanding, { SCT_LANDING_KIND } from './SctPublicLanding';
import './sctPublic.css';

const STEP = Object.freeze({
  LOADING: 'LOADING',
  ENTRY: 'ENTRY',
  IDENTITY_CONSENT: 'IDENTITY_CONSENT',
  VERIFY: 'VERIFY',
  GUARDIAN: 'GUARDIAN',
  CONSENT: 'CONSENT',
  ITEMS: 'ITEMS',
  REVIEW: 'REVIEW',
  DONE: 'DONE',
  EXPIRED: 'EXPIRED',
  CANCELLED: 'CANCELLED',
  REISSUED: 'REISSUED',
  INVALID_LINK: 'INVALID_LINK',
  LINK_SESSION_EXPIRED: 'LINK_SESSION_EXPIRED',
  ALREADY: 'ALREADY',
  ERROR: 'ERROR'
});

/**
 * @param {unknown} error
 * @returns {boolean}
 */
const isIdentityContactConsentRequiredError = (error) => {
  if (error == null || typeof error !== 'object') {
    return false;
  }
  const body = error.response && typeof error.response.data === 'object'
    ? error.response.data
    : null;
  const code = (body && (body.errorCode || body.code))
    || error.errorCode
    || error.code
    || '';
  return String(code) === SCT_ERROR_CODE.IDENTITY_CONTACT_CONSENT_REQUIRED;
};

const LANDING_STEPS = Object.freeze([
  STEP.ENTRY,
  STEP.EXPIRED,
  STEP.CANCELLED,
  STEP.REISSUED,
  STEP.ALREADY
]);

/**
 * @returns {JSX.Element}
 */
const SctPublicPage = () => {
  const { token } = useParams();
  const rootRef = useRef(null);
  useSctVisualViewport(rootRef);

  const [step, setStep] = useState(STEP.LOADING);
  const [meta, setMeta] = useState(null);
  const [form, setForm] = useState(null);
  const [errorMsg, setErrorMsg] = useState('');
  const [verifySessionId, setVerifySessionId] = useState('');
  const [channel, setChannel] = useState(SCT_CHANNEL.PHONE);
  const [phone, setPhone] = useState('');
  const [email, setEmail] = useState('');
  const [otpCode, setOtpCode] = useState('');
  const [otpSent, setOtpSent] = useState(false);
  const [otpHint, setOtpHint] = useState('');
  const [verifyError, setVerifyError] = useState('');
  const [busy, setBusy] = useState(false);
  const [resumePending, setResumePending] = useState(false);

  const [consentStatus, setConsentStatus] = useState(null);
  const [identityConsentAgreed, setIdentityConsentAgreed] = useState(false);
  const [identityConsentLocalSatisfied, setIdentityConsentLocalSatisfied] = useState(false);
  const [sensitiveAgreed, setSensitiveAgreed] = useState(false);
  const [instructionRead, setInstructionRead] = useState(false);
  const [signerName, setSignerName] = useState('');
  const [childNameConfirm, setChildNameConfirm] = useState('');
  const [guardianName, setGuardianName] = useState('');
  const [guardianRelation, setGuardianRelation] = useState('');
  const [guardianAgreed, setGuardianAgreed] = useState(false);

  const [answersMap, setAnswersMap] = useState({});
  const [pageIndex, setPageIndex] = useState(0);
  const [paused, setPaused] = useState(false);
  const [pendingSubmitAfterVerify, setPendingSubmitAfterVerify] = useState(false);
  const pendingSubmitRef = useRef(false);
  const navLockRef = useRef(false);
  const [navBusy, setNavBusy] = useState(false);

  const formType = meta?.formType || form?.formType || SCT_FORM_TYPE.ADULT;
  const isChild = formType === SCT_FORM_TYPE.CHILD || formType === SCT_FORM_TYPE.ISCT_Y50;
  const perPage = SCT_ITEMS_PER_PAGE[formType] || SCT_ITEMS_PER_PAGE.ADULT;
  const items = form?.items || [];
  const demographicFields = useMemo(
    () => parseSctHeaderFields(form?.headerFieldsJson),
    [form?.headerFieldsJson]
  );

  const answersByItemNo = useMemo(() => {
    const map = {};
    Object.values(answersMap).forEach((a) => {
      const item = items.find((it) => it.formItemId === a.formItemId);
      if (item) map[item.itemNo] = a;
    });
    return map;
  }, [answersMap, items]);

  const { statusText, status, saveNow } = useSctDraftAutosave({
    token,
    verifySessionId,
    answersMap,
    // REVIEW 포함 — 제출 직전 saveNow 가 실제로 서버 저장을 확인한다(no-op 금지).
    enabled: (step === STEP.ITEMS || step === STEP.REVIEW) && Boolean(verifySessionId)
  });

  const loadMeta = useCallback(async() => {
    if (!token) {
      setStep(STEP.INVALID_LINK);
      return;
    }
    setBusy(true);
    try {
      const data = await fetchSctPublicMeta(token);
      // 방어: null/빈 메타는 ENTRY 시작 셸로 가지 않음(토큰 존재 여부 비공개)
      if (data == null || typeof data !== 'object' || !data.status) {
        setMeta(null);
        setStep(STEP.INVALID_LINK);
        return;
      }
      setMeta(data);
      if (data.verifyChannelHint === SCT_CHANNEL.EMAIL) {
        setChannel(SCT_CHANNEL.EMAIL);
      } else if (data.verifyChannelHint === SCT_CHANNEL.PHONE) {
        setChannel(SCT_CHANNEL.PHONE);
      }
      if (data.identityConsentSatisfied) {
        setIdentityConsentLocalSatisfied(true);
      }
      if (data.status === SCT_STATUS.SUBMITTED) {
        setStep(STEP.ALREADY);
      } else if (data.status === SCT_STATUS.REISSUED) {
        setStep(STEP.REISSUED);
      } else if (data.status === SCT_STATUS.CANCELLED) {
        setStep(STEP.CANCELLED);
      } else if (data.status === SCT_STATUS.EXPIRED) {
        setStep(STEP.EXPIRED);
      } else {
        // 같은 단말이면 재인증 없이 이어쓴다(HttpOnly 단말 쿠키). 아니면 effect 가 ENTRY 로 보낸다.
        setResumePending(true);
      }
    } catch (error) {
      const statusCode = error?.status ?? error?.response?.status;
      if (isSctLinkSessionExpiredError(error)) {
        setStep(STEP.LINK_SESSION_EXPIRED);
      } else if (isSctLinkCancelledError(error)) {
        setStep(STEP.CANCELLED);
      } else if (statusCode === 410) {
        setStep(STEP.EXPIRED);
      } else if (statusCode === 404) {
        setStep(STEP.INVALID_LINK);
      } else {
        setErrorMsg(resolveSctPublicErrorMessage(error, SCT_UI.LOAD_FAIL));
        setStep(STEP.ERROR);
      }
    } finally {
      setBusy(false);
    }
  }, [token]);

  useEffect(() => {
    loadMeta();
  }, [loadMeta]);

  // 레거시 localStorage 답변 키 정리 (이탈·만료·언마운트)
  useEffect(() => {
    if (step === STEP.EXPIRED || step === STEP.CANCELLED || step === STEP.REISSUED
      || step === STEP.INVALID_LINK || step === STEP.LINK_SESSION_EXPIRED) {
      clearSctPublicDraft(token);
    }
  }, [step, token]);

  useEffect(() => () => {
    clearSctPublicDraft(token);
  }, [token]);

  useEffect(() => {
    if (!LANDING_STEPS.includes(step) && step !== STEP.INVALID_LINK
      && step !== STEP.LINK_SESSION_EXPIRED) return undefined;
    const prevTitle = document.title;
    document.title = SCT_UI.LANDING_OG_TITLE;
    const ensureMeta = (attr, key, content) => {
      let el = document.querySelector(`meta[${attr}="${key}"]`);
      if (!el) {
        el = document.createElement('meta');
        el.setAttribute(attr, key);
        document.head.appendChild(el);
      }
      el.setAttribute('content', content);
    };
    ensureMeta('property', 'og:title', SCT_UI.LANDING_OG_TITLE);
    ensureMeta('property', 'og:description', SCT_UI.LANDING_OG_DESCRIPTION);
    ensureMeta('name', 'description', SCT_UI.LANDING_OG_DESCRIPTION);
    return () => {
      document.title = prevTitle;
    };
  }, [step]);

  useEffect(() => {
    const onFocusIn = (e) => {
      const t = e.target;
      if (!t || (t.tagName !== 'TEXTAREA' && t.tagName !== 'INPUT')) return;
      window.setTimeout(() => {
        t.scrollIntoView({ block: 'center', behavior: 'smooth' });
      }, SCT_DEFAULTS.FOCUS_SCROLL_DELAY_MS);
    };
    document.addEventListener('focusin', onFocusIn);
    return () => document.removeEventListener('focusin', onFocusIn);
  }, []);

  const hasIdentityConsent = Boolean(
    identityConsentLocalSatisfied || meta?.identityConsentSatisfied
  );

  const openVerifyOrIdentityConsent = () => {
    if (hasIdentityConsent) {
      setStep(STEP.VERIFY);
    } else {
      setIdentityConsentAgreed(false);
      setStep(STEP.IDENTITY_CONSENT);
    }
  };

  const goToReVerify = useCallback(() => {
    setVerifySessionId('');
    setVerifyError('');
    setOtpCode('');
    setOtpSent(false);
    setOtpHint('');
    if (identityConsentLocalSatisfied || meta?.identityConsentSatisfied) {
      setStep(STEP.VERIFY);
    } else {
      setIdentityConsentAgreed(false);
      setStep(STEP.IDENTITY_CONSENT);
    }
  }, [identityConsentLocalSatisfied, meta?.identityConsentSatisfied]);

  /**
   * 본인확인 재개 후 대기 중이던 제출 완료.
   * @param {string} sid
   * @param {Record<string, { formItemId: number, answerText?: string, notApplicable?: boolean }>} mergedAnswers
   */
  const completePendingSubmit = async(sid, mergedAnswers) => {
    const answers = Object.values(mergedAnswers || {})
      .filter((a) => a && a.formItemId != null);
    await saveSctDraft(token, { verifySessionId: sid, answers });
    await submitSct(token, { verifySessionId: sid });
    clearSctPublicDraft(token);
    pendingSubmitRef.current = false;
    setPendingSubmitAfterVerify(false);
    setVerifyError('');
    setStep(STEP.DONE);
  };

  const applyFormAndGoItems = async(sid, consent) => {
    const formData = await fetchSctPublicForm(token, sid);
    setForm(formData);
    if (formData?.consent) {
      setConsentStatus(formData.consent);
    } else if (consent) {
      setConsentStatus(consent);
    }
    const itemsList = formData?.items || [];
    const serverAnswers = {};
    itemsList.forEach((it) => {
      if (it.answerText != null || it.notApplicable) {
        serverAnswers[it.formItemId] = {
          formItemId: it.formItemId,
          answerText: it.answerText || '',
          notApplicable: Boolean(it.notApplicable)
        };
      }
    });
    // 서버 암호화 draft만 사용. localStorage 답변 본문 병합 금지.
    clearSctPublicDraft(token);
    const nextAnswers = serverAnswers;
    setAnswersMap(nextAnswers);
    if (formData?.status === SCT_STATUS.SUBMITTED) {
      setStep(STEP.ALREADY);
      return nextAnswers;
    }
    // 재방문 재개: 첫 미답 문항 페이지, 전부 답했으면 마지막 답 페이지
    const isAnswered = (it) => {
      const a = nextAnswers[it.formItemId] || nextAnswers[String(it.formItemId)];
      if (a?.notApplicable) return true;
      if (a?.answerText && String(a.answerText).trim()) return true;
      return false;
    };
    if (meta?.hasDraft || Object.keys(nextAnswers).length > 0 || itemsList.some(isAnswered)) {
      const firstUnansweredIdx = itemsList.findIndex((it) => !isAnswered(it));
      let resumeIdx = 0;
      if (firstUnansweredIdx >= 0) {
        resumeIdx = firstUnansweredIdx;
      } else if (itemsList.length > 0) {
        let lastAnsweredIdx = 0;
        itemsList.forEach((it, idx) => {
          if (isAnswered(it)) lastAnsweredIdx = idx;
        });
        resumeIdx = lastAnsweredIdx;
      }
      setPageIndex(Math.floor(resumeIdx / perPage));
    } else {
      setPageIndex(0);
    }
    setStep(STEP.ITEMS);
    return nextAnswers;
  };

  const handleIdentityConsentAgree = async() => {
    if (!identityConsentAgreed) {
      setVerifyError(SCT_UI.VALIDATE_REQUIRED);
      return;
    }
    setBusy(true);
    setVerifyError('');
    try {
      await saveSctConsent(token, {
        consentType: SCT_CONSENT_TYPE.IDENTITY_CONTACT,
        agreed: true
      });
      setIdentityConsentLocalSatisfied(true);
      setMeta((prev) => (prev ? { ...prev, identityConsentSatisfied: true } : prev));
      setStep(STEP.VERIFY);
    } catch (error) {
      setVerifyError(resolveSctPublicErrorMessage(error, SCT_UI.VALIDATE_REQUIRED));
    } finally {
      setBusy(false);
    }
  };

  /**
   * verify/confirm 성공 후 공통 세션 적용.
   * @param {object} res
   */
  const applyVerifySuccess = async(res) => {
    const sid = res?.verifySessionId;
    if (!sid) {
      setVerifyError(SCT_UI.MISMATCH);
      return;
    }
    setVerifySessionId(sid);
    const consent = res?.consent || null;
    setConsentStatus(consent);
    if (consent?.revoked) {
      setErrorMsg(SCT_UI.LOAD_FAIL);
      setStep(STEP.ERROR);
      return;
    }
    if (consent?.satisfied) {
      const merged = await applyFormAndGoItems(sid, consent);
      if (pendingSubmitRef.current || pendingSubmitAfterVerify) {
        try {
          await completePendingSubmit(sid, merged);
        } catch (submitError) {
          if (isSctVerifyRequiredError(submitError)) {
            clearSctPublicDraft(token);
            pendingSubmitRef.current = true;
            setPendingSubmitAfterVerify(true);
            setVerifyError(SCT_UI.VERIFY_TO_SUBMIT);
            setStep(STEP.REVIEW);
          } else {
            setVerifyError(resolveSctPublicErrorMessage(submitError, SCT_UI.LOAD_FAIL));
            setStep(STEP.REVIEW);
          }
        }
      }
      return;
    }
    if (consent?.guardianRequired) {
      setStep(STEP.GUARDIAN);
    } else {
      setStep(STEP.CONSENT);
    }
  };

  // 같은 링크 재진입(새로고침·새 탭): 단말 쿠키가 유효하면 OTP 없이 서버 저장 답부터 이어쓰기.
  // 쿠키가 없거나 무효(다른 단말·링크만 가진 제3자)면 기존 본인확인(ENTRY → OTP).
  useEffect(() => {
    if (!resumePending) return;
    setResumePending(false);
    (async() => {
      try {
        const res = await resumeSctDeviceSession(token);
        if (res?.verifySessionId) {
          await applyVerifySuccess(res);
          return;
        }
      } catch (error) {
        // 재개 실패는 항상 본인확인으로 되돌린다(fail-closed)
      }
      setStep(STEP.ENTRY);
    })();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [resumePending, token]);

  const handleIdentityConsentRequired = (error) => {
    if (!isIdentityContactConsentRequiredError(error)) {
      return false;
    }
    setIdentityConsentLocalSatisfied(false);
    setIdentityConsentAgreed(false);
    setMeta((prev) => (prev ? { ...prev, identityConsentSatisfied: false } : prev));
    setStep(STEP.IDENTITY_CONSENT);
    return true;
  };

  const handleOtpSend = async() => {
    setVerifyError('');
    setOtpHint('');
    if (!hasIdentityConsent) {
      setIdentityConsentAgreed(false);
      setStep(STEP.IDENTITY_CONSENT);
      return;
    }
    const trimmed = phone.trim();
    if (!trimmed) {
      setVerifyError(SCT_UI.VALIDATE_REQUIRED);
      return;
    }
    setBusy(true);
    try {
      const res = await sendSctIdentityOtp(token, { phone: trimmed });
      setOtpSent(true);
      setOtpCode('');
      setOtpHint(res?.maskedPhone
        ? `${SCT_UI.OTP_SENT_HINT} (${res.maskedPhone})`
        : SCT_UI.OTP_SENT_HINT);
    } catch (error) {
      if (handleIdentityConsentRequired(error)) {
        return;
      }
      setVerifyError(resolveSctPublicErrorMessage(error, SCT_UI.MISMATCH));
    } finally {
      setBusy(false);
    }
  };

  const handleOtpConfirm = async() => {
    setVerifyError('');
    if (!hasIdentityConsent) {
      setIdentityConsentAgreed(false);
      setStep(STEP.IDENTITY_CONSENT);
      return;
    }
    const trimmedPhone = phone.trim();
    const trimmedCode = otpCode.trim();
    if (!trimmedPhone || !trimmedCode) {
      setVerifyError(SCT_UI.VALIDATE_REQUIRED);
      return;
    }
    setBusy(true);
    try {
      const res = await confirmSctIdentityOtp(token, {
        phone: trimmedPhone,
        code: trimmedCode
      });
      await applyVerifySuccess(res);
    } catch (error) {
      if (handleIdentityConsentRequired(error)) {
        return;
      }
      setVerifyError(resolveSctPublicErrorMessage(error, SCT_UI.MISMATCH));
    } finally {
      setBusy(false);
    }
  };

  const handleVerify = async() => {
    setVerifyError('');
    if (!hasIdentityConsent) {
      setIdentityConsentAgreed(false);
      setStep(STEP.IDENTITY_CONSENT);
      return;
    }
    if (channel === SCT_CHANNEL.PHONE) {
      if (otpSent) {
        await handleOtpConfirm();
      } else {
        await handleOtpSend();
      }
      return;
    }
    const body = { email: email.trim() };
    if (!body.email) {
      setVerifyError(SCT_UI.VALIDATE_REQUIRED);
      return;
    }
    setBusy(true);
    try {
      const res = await verifySctPublic(token, body);
      await applyVerifySuccess(res);
    } catch (error) {
      if (handleIdentityConsentRequired(error)) {
        return;
      }
      setVerifyError(resolveSctPublicErrorMessage(error, SCT_UI.MISMATCH));
    } finally {
      setBusy(false);
    }
  };

  const handleGuardianComplete = async() => {
    if (!guardianName.trim() || !guardianRelation.trim() || !guardianAgreed) {
      setVerifyError(SCT_UI.VALIDATE_REQUIRED);
      return;
    }
    setBusy(true);
    try {
      await saveSctConsent(token, {
        verifySessionId,
        consentType: SCT_CONSENT_TYPE.GUARDIAN_UNDER_14,
        agreed: true,
        guardianName: guardianName.trim(),
        guardianRelation: guardianRelation.trim()
      });
      setVerifyError('');
      setStep(STEP.CONSENT);
    } catch (error) {
      setVerifyError(resolveSctPublicErrorMessage(error, SCT_UI.VALIDATE_REQUIRED));
    } finally {
      setBusy(false);
    }
  };

  const handleConsentStart = async() => {
    const under14 = Boolean(consentStatus?.requiresGuardian)
      || consentStatus?.signerBand === SCT_SIGNER_BAND.UNDER_14
      || formType === SCT_FORM_TYPE.CHILD;
    const needsSelfSign = Boolean(consentStatus?.selfSignatureRequired) && !under14;
    if (!sensitiveAgreed || !instructionRead) {
      setVerifyError(SCT_UI.VALIDATE_REQUIRED);
      return;
    }
    if (needsSelfSign && !signerName.trim()) {
      setVerifyError(SCT_UI.VALIDATE_REQUIRED);
      return;
    }
    if (under14 && (!guardianName.trim() || !guardianRelation.trim())) {
      setVerifyError(SCT_UI.VALIDATE_REQUIRED);
      return;
    }
    setBusy(true);
    try {
      const payload = {
        verifySessionId,
        consentType: SCT_CONSENT_TYPE.SENSITIVE_INFO,
        agreed: true
      };
      if (under14) {
        payload.guardianName = guardianName.trim();
        payload.guardianRelation = guardianRelation.trim();
        if (childNameConfirm.trim()) {
          payload.childNameConfirm = childNameConfirm.trim();
        }
      } else {
        payload.signerName = signerName.trim();
      }
      await saveSctConsent(token, payload);
      if (under14 && consentStatus?.guardianRequired) {
        await saveSctConsent(token, {
          verifySessionId,
          consentType: SCT_CONSENT_TYPE.GUARDIAN_UNDER_14,
          agreed: true,
          guardianName: guardianName.trim(),
          guardianRelation: guardianRelation.trim()
        });
      }
      setVerifyError('');
      const merged = await applyFormAndGoItems(verifySessionId, { ...consentStatus, satisfied: true });
      if (pendingSubmitRef.current || pendingSubmitAfterVerify) {
        try {
          await completePendingSubmit(verifySessionId, merged);
        } catch (submitError) {
          if (isSctVerifyRequiredError(submitError)) {
            clearSctPublicDraft(token);
            pendingSubmitRef.current = true;
            setPendingSubmitAfterVerify(true);
            setVerifyError(SCT_UI.VERIFY_TO_SUBMIT);
            setStep(STEP.REVIEW);
          } else {
            setVerifyError(resolveSctPublicErrorMessage(submitError, SCT_UI.LOAD_FAIL));
            setStep(STEP.REVIEW);
          }
        }
      }
    } catch (error) {
      if (isSctVerifyRequiredError(error)) {
        clearSctPublicDraft(token);
        pendingSubmitRef.current = true;
        setPendingSubmitAfterVerify(true);
        setVerifyError(SCT_UI.VERIFY_TO_SUBMIT);
        setStep(STEP.REVIEW);
      } else {
        setVerifyError(resolveSctPublicErrorMessage(error, SCT_UI.VALIDATE_REQUIRED));
      }
    } finally {
      setBusy(false);
    }
  };

  const totalPages = Math.max(1, Math.ceil(items.length / perPage));
  // 중복 클릭·재개 계산 오차로 pageIndex 가 범위를 벗어나도 화면은 항상 유효한 단계를 보여 준다.
  const currentPage = Math.min(Math.max(pageIndex, 0), totalPages - 1);

  const pageItems = useMemo(() => {
    const start = currentPage * perPage;
    return items.slice(start, start + perPage);
  }, [items, currentPage, perPage]);

  const pageFrom = pageItems[0]?.itemNo;
  const pageTo = pageItems[pageItems.length - 1]?.itemNo;

  const updateAnswer = (item, next) => {
    setAnswersMap((prev) => ({
      ...prev,
      [item.formItemId]: {
        formItemId: item.formItemId,
        answerText: next.answerText || '',
        notApplicable: Boolean(next.notApplicable)
      }
    }));
  };

  const goPrev = () => {
    if (navLockRef.current) return;
    if (currentPage <= 0) {
      setStep(STEP.CONSENT);
      return;
    }
    setPageIndex(currentPage - 1);
  };

  const goNext = async() => {
    // 저장 대기 중 연속 클릭이 단계를 건너뛰거나 마지막을 넘기지 않도록 한 번에 하나만 처리
    if (navLockRef.current) return;
    navLockRef.current = true;
    setNavBusy(true);
    try {
      await saveNow();
      if (currentPage >= totalPages - 1) {
        setStep(STEP.REVIEW);
        return;
      }
      setPageIndex(currentPage + 1);
    } finally {
      navLockRef.current = false;
      setNavBusy(false);
    }
  };

  const handleSubmit = async() => {
    setBusy(true);
    try {
      const saved = await saveNow();
      if (!saved?.ok) {
        // 저장 실패 시 제출하지 않는다. 화면의 답은 그대로 둔다.
        setVerifyError(saved?.status === SCT_SAVE_STATUS.LINK_EXPIRED
          ? SCT_UI.LINK_SESSION_EXPIRED
          : SCT_UI.SAVE_BEFORE_SUBMIT_FAIL);
        return;
      }
      await submitSct(token, { verifySessionId });
      clearSctPublicDraft(token);
      pendingSubmitRef.current = false;
      setPendingSubmitAfterVerify(false);
      setVerifyError('');
      setStep(STEP.DONE);
    } catch (error) {
      if (isSctVerifyRequiredError(error)) {
        clearSctPublicDraft(token);
        pendingSubmitRef.current = true;
        setPendingSubmitAfterVerify(true);
        setVerifyError(SCT_UI.VERIFY_TO_SUBMIT);
      } else if (isSctLinkUnusableError(error)) {
        setVerifyError(isSctLinkSessionExpiredError(error)
          ? SCT_UI.LINK_SESSION_EXPIRED
          : resolveSctPublicErrorMessage(error, SCT_UI.LINK_SESSION_EXPIRED));
      } else {
        setVerifyError(resolveSctPublicErrorMessage(error, SCT_UI.LOAD_FAIL));
      }
    } finally {
      setBusy(false);
    }
  };

  const saveFailed = status === SCT_SAVE_STATUS.OFFLINE || status === SCT_SAVE_STATUS.LINK_EXPIRED;

  const isVerifyRequiredUi = pendingSubmitAfterVerify
    || verifyError === SCT_UI.VERIFY_TO_SUBMIT;

  const counts = useMemo(() => {
    let answered = 0;
    let na = 0;
    let blank = 0;
    const blankList = [];
    items.forEach((it) => {
      const a = answersMap[it.formItemId];
      if (a?.notApplicable) {
        na += 1;
        answered += 1;
      } else if (a?.answerText && String(a.answerText).trim()) {
        answered += 1;
      } else {
        blank += 1;
        blankList.push(it.itemNo);
      }
    });
    return { answered, na, blank, blankList };
  }, [answersMap, items]);

  const kindLabel = SCT_FORM_TYPE_LABEL[formType] || formType;
  const appClass = [
    SCT_CSS.APP,
    isChild ? SCT_CSS.APP_CHILD : ''
  ].filter(Boolean).join(' ');

  const renderTop = (sub, showSave) => (
    <header className={SCT_CSS.TOP}>
      <div className="mg-v2-sct-top__row">
        <div className="mg-v2-sct-top__title">
          {SCT_UI.BRAND}
          {sub ? <small>{sub}</small> : null}
        </div>
        {showSave && statusText ? (
          <span
            className={`${SCT_CSS.SAVE}${saveFailed ? ' is-offline' : ''}${status === SCT_SAVE_STATUS.SAVING ? ' is-saving' : ''}`}
            role="status"
          >
            <i aria-hidden="true" />
            {statusText}
          </span>
        ) : null}
      </div>
      {showSave ? (
        <SctProgressTicks
          answersMap={answersByItemNo}
          currentFrom={pageFrom}
          currentTo={pageTo}
        />
      ) : null}
    </header>
  );

  const checkBtn = (checked, onToggle, label) => (
    <div className="mg-v2-sct-check">
      <button
        type="button"
        role="checkbox"
        aria-checked={checked}
        aria-label={label}
        onClick={onToggle}
      >
        {checked ? '✓' : ''}
      </button>
      <span>{label}</span>
    </div>
  );

  let body = null;
  let bar = null;

  if (step === STEP.LOADING) {
    body = <p className="mg-v2-sct-lead">{SCT_UI.LOADING}</p>;
  } else if (step === STEP.ERROR) {
    body = <p className="mg-v2-sct-alert" role="alert"><SafeText>{errorMsg}</SafeText></p>;
  } else if (step === STEP.INVALID_LINK) {
    body = (
      <>
        <h1 className="mg-v2-sct-h1">{SCT_UI.INVALID_LINK_TITLE}</h1>
        <p className="mg-v2-sct-lead">{SCT_UI.INVALID_LINK_BODY}</p>
      </>
    );
  } else if (step === STEP.LINK_SESSION_EXPIRED) {
    body = (
      <>
        <h1 className="mg-v2-sct-h1">{SCT_UI.LINK_SESSION_EXPIRED_TITLE}</h1>
        <p className="mg-v2-sct-lead">{SCT_UI.LINK_SESSION_EXPIRED_BODY}</p>
      </>
    );
  } else if (step === STEP.DONE) {
    body = (
      <>
        <h1 className="mg-v2-sct-h1">{SCT_UI.DONE_TITLE}</h1>
        <p className="mg-v2-sct-lead">{SCT_UI.DONE_BODY}</p>
      </>
    );
  } else if (LANDING_STEPS.includes(step)) {
    const landingKind = step === STEP.EXPIRED
      ? SCT_LANDING_KIND.EXPIRED
      : step === STEP.CANCELLED
        ? SCT_LANDING_KIND.CANCELLED
        : step === STEP.REISSUED
          ? SCT_LANDING_KIND.REISSUED
          : step === STEP.ALREADY
            ? SCT_LANDING_KIND.SUBMITTED
            : SCT_LANDING_KIND.INVITE;
    body = (
      <SctPublicLanding
        kind={landingKind}
        meta={meta || {}}
        resumed={Boolean(meta?.hasDraft)}
        onStart={openVerifyOrIdentityConsent}
      />
    );
    bar = null;
  } else if (step === STEP.IDENTITY_CONSENT) {
    body = (
      <div data-testid={SCT_TEST_ID.IDENTITY_CONSENT_STEP}>
        {renderTop(SCT_UI.STEP_IDENTITY_CONSENT, false)}
        <h1 className="mg-v2-sct-h1">
          {toDisplayString(
            meta?.identityConsentTitle,
            SCT_UI.IDENTITY_CONSENT_FALLBACK_TITLE
          )}
        </h1>
        {verifyError ? (
          <div className="mg-v2-sct-alert" role="alert"><SafeText>{verifyError}</SafeText></div>
        ) : null}
        <div className="mg-v2-sct-consent-body">
          <SafeText>
            {toDisplayString(
              meta?.identityConsentBody,
              SCT_UI.IDENTITY_CONSENT_REQUIRED
            )}
          </SafeText>
        </div>
        {checkBtn(
          identityConsentAgreed,
          () => setIdentityConsentAgreed((v) => !v),
          SCT_UI.IDENTITY_CONSENT_REQUIRED
        )}
      </div>
    );
    bar = (
      <SctThumbBar
        primaryLabel={SCT_UI.IDENTITY_CONSENT_CONTINUE}
        onPrimary={handleIdentityConsentAgree}
        primaryDisabled={!identityConsentAgreed}
        loading={busy}
        secondaryLabel={SCT_UI.PREV}
        onSecondary={() => setStep(STEP.ENTRY)}
      />
    );
  } else if (step === STEP.VERIFY) {
    const phoneChannel = channel === SCT_CHANNEL.PHONE;
    const verifyPrimaryLabel = phoneChannel
      ? (otpSent ? SCT_UI.OTP_CONFIRM : SCT_UI.OTP_SEND)
      : SCT_UI.VERIFY_SUBMIT;
    body = (
      <>
        {renderTop(SCT_UI.VERIFY, false)}
        <h1 className="mg-v2-sct-h1">{SCT_UI.VERIFY}</h1>
        <p className="mg-v2-sct-lead">질문지를 받은 연락처를 입력해 주세요.</p>
        <div className="mg-v2-sct-seg" role="radiogroup" aria-label="받은 곳">
          <MGButton
            type="button"
            variant={channel === SCT_CHANNEL.PHONE ? 'primary' : 'outline'}
            preventDoubleClick={false}
            onClick={() => {
              setChannel(SCT_CHANNEL.PHONE);
              setOtpSent(false);
              setOtpCode('');
              setOtpHint('');
            }}
          >
            {SCT_UI.PHONE_SEGMENT}
          </MGButton>
          <MGButton
            type="button"
            variant={channel === SCT_CHANNEL.EMAIL ? 'primary' : 'outline'}
            preventDoubleClick={false}
            onClick={() => {
              setChannel(SCT_CHANNEL.EMAIL);
              setOtpSent(false);
              setOtpCode('');
              setOtpHint('');
            }}
          >
            {SCT_UI.EMAIL_SEGMENT}
          </MGButton>
        </div>
        {meta?.verifyChannelHint ? (
          <p className={SCT_CSS.CAPTION}>
            {meta.verifyChannelHint === SCT_CHANNEL.EMAIL
              ? SCT_UI.EMAIL_SEGMENT
              : SCT_UI.PHONE_SEGMENT}
          </p>
        ) : null}
        {verifyError ? (
          <div className="mg-v2-sct-alert" role="alert"><SafeText>{verifyError}</SafeText></div>
        ) : null}
        {otpHint ? (
          <p className={SCT_CSS.CAPTION}><SafeText>{otpHint}</SafeText></p>
        ) : null}
        {phoneChannel ? (
          <>
            <div className="mg-v2-sct-field">
              <label htmlFor="sct-phone">{SCT_UI.PHONE_SEGMENT}</label>
              <input
                id="sct-phone"
                type="tel"
                inputMode="tel"
                autoComplete="tel"
                value={phone}
                aria-invalid={Boolean(verifyError)}
                onChange={(e) => {
                  setPhone(e.target.value);
                  setOtpSent(false);
                  setOtpCode('');
                  setOtpHint('');
                }}
              />
            </div>
            {otpSent ? (
              <div className="mg-v2-sct-field">
                <label htmlFor="sct-otp-code">{SCT_UI.OTP_CODE}</label>
                <input
                  id="sct-otp-code"
                  data-testid={SCT_TEST_ID.OTP_CODE}
                  type="text"
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  value={otpCode}
                  aria-invalid={Boolean(verifyError)}
                  onChange={(e) => setOtpCode(e.target.value)}
                />
              </div>
            ) : null}
          </>
        ) : (
          <div className="mg-v2-sct-field">
            <label htmlFor="sct-email">{SCT_UI.EMAIL_SEGMENT}</label>
            <input
              id="sct-email"
              type="email"
              autoComplete="email"
              value={email}
              aria-invalid={Boolean(verifyError)}
              onChange={(e) => setEmail(e.target.value)}
            />
          </div>
        )}
      </>
    );
    bar = (
      <SctThumbBar
        primaryLabel={verifyPrimaryLabel}
        onPrimary={handleVerify}
        primaryDisabled={!hasIdentityConsent}
        loading={busy}
        secondaryLabel={otpSent && phoneChannel ? SCT_UI.OTP_RESEND : SCT_UI.PREV}
        onSecondary={otpSent && phoneChannel
          ? () => {
            setOtpSent(false);
            setOtpCode('');
            setOtpHint('');
            setVerifyError('');
          }
          : () => setStep(STEP.ENTRY)}
        primaryTestId={phoneChannel
          ? (otpSent ? SCT_TEST_ID.OTP_CONFIRM : SCT_TEST_ID.OTP_SEND)
          : undefined}
      />
    );
  } else if (step === STEP.GUARDIAN) {
    body = (
      <div data-testid={SCT_TEST_ID.GUARDIAN_STEP}>
        {renderTop('보호자 동의', false)}
        <h1 className="mg-v2-sct-h1">보호자 동의</h1>
        <p className="mg-v2-sct-lead">{SCT_UI.CHILD_GUARD_HINT}</p>
        {verifyError ? (
          <div className="mg-v2-sct-alert" role="alert"><SafeText>{verifyError}</SafeText></div>
        ) : null}
        <div className="mg-v2-sct-field">
          <label htmlFor="sct-g-name">{SCT_UI.GUARDIAN_NAME}</label>
          <input id="sct-g-name" value={guardianName} onChange={(e) => setGuardianName(e.target.value)} />
        </div>
        <div className="mg-v2-sct-field">
          <label htmlFor="sct-g-rel">{SCT_UI.GUARDIAN_RELATION}</label>
          <input id="sct-g-rel" value={guardianRelation} onChange={(e) => setGuardianRelation(e.target.value)} />
        </div>
        <div className="mg-v2-sct-consent-body">
          <SafeText>
            {toDisplayString(
              consentStatus?.guardianConsentBody,
              SCT_UI.GUARDIAN_REQUIRED
            )}
          </SafeText>
        </div>
        {checkBtn(guardianAgreed, () => setGuardianAgreed((v) => !v), SCT_UI.GUARDIAN_REQUIRED)}
        <p className={SCT_CSS.CAPTION}>{SCT_UI.CONSENT_OPTIONAL_NOTE}</p>
        <p className={SCT_CSS.CAPTION}>{SCT_UI.CONSENT_REUSE_HINT}</p>
      </div>
    );
    bar = (
      <SctThumbBar
        primaryLabel={SCT_UI.GUARDIAN_DONE}
        onPrimary={handleGuardianComplete}
        primaryDisabled={!guardianAgreed || !guardianName.trim() || !guardianRelation.trim()}
        loading={busy}
      />
    );
  } else if (step === STEP.CONSENT) {
    const under14 = Boolean(consentStatus?.requiresGuardian)
      || consentStatus?.signerBand === SCT_SIGNER_BAND.UNDER_14
      || formType === SCT_FORM_TYPE.CHILD;
    const needsSelfSign = Boolean(consentStatus?.selfSignatureRequired) && !under14;
    body = (
      <div data-testid={SCT_TEST_ID.CONSENT_STEP}>
        {renderTop(SCT_UI.STEP_CONSENT, false)}
        <h1 className="mg-v2-sct-h1">
          {toDisplayString(consentStatus?.sensitiveConsentTitle, '실시 안내 및 동의')}
        </h1>
        <div className="mg-v2-sct-consent-body">
          <SafeText>
            {toDisplayString(
              consentStatus?.sensitiveConsentBody,
              form?.instructionText || ''
            )}
          </SafeText>
        </div>
        {verifyError ? (
          <div className="mg-v2-sct-alert" role="alert"><SafeText>{verifyError}</SafeText></div>
        ) : null}
        {checkBtn(sensitiveAgreed, () => setSensitiveAgreed((v) => !v), SCT_UI.SENSITIVE_REQUIRED)}
        {checkBtn(instructionRead, () => setInstructionRead((v) => !v), SCT_UI.INSTRUCTION_READ)}
        {needsSelfSign ? (
          <div className="mg-v2-sct-field">
            <label htmlFor="sct-signer">{SCT_UI.SIGNER_NAME}</label>
            <input
              id="sct-signer"
              value={signerName}
              onChange={(e) => setSignerName(e.target.value)}
            />
          </div>
        ) : null}
        {under14 ? (
          <>
            <div className="mg-v2-sct-field">
              <label htmlFor="sct-g-name-c">{SCT_UI.GUARDIAN_NAME}</label>
              <input
                id="sct-g-name-c"
                value={guardianName}
                onChange={(e) => setGuardianName(e.target.value)}
              />
            </div>
            <div className="mg-v2-sct-field">
              <label htmlFor="sct-g-rel-c">{SCT_UI.GUARDIAN_RELATION}</label>
              <input
                id="sct-g-rel-c"
                value={guardianRelation}
                onChange={(e) => setGuardianRelation(e.target.value)}
              />
            </div>
            {consentStatus?.childNameOptional ? (
              <div className="mg-v2-sct-field">
                <label htmlFor="sct-child-name">{SCT_UI.CHILD_NAME_CONFIRM}</label>
                <input
                  id="sct-child-name"
                  value={childNameConfirm}
                  onChange={(e) => setChildNameConfirm(e.target.value)}
                />
              </div>
            ) : null}
          </>
        ) : null}
        <p className={SCT_CSS.CAPTION}>{SCT_UI.CONSENT_OPTIONAL_NOTE}</p>
        <p className={SCT_CSS.CAPTION}>{SCT_UI.CONSENT_REUSE_HINT}</p>
      </div>
    );
    const consentReady = sensitiveAgreed
      && instructionRead
      && (!needsSelfSign || Boolean(signerName.trim()))
      && (!under14 || (Boolean(guardianName.trim()) && Boolean(guardianRelation.trim())));
    bar = (
      <SctThumbBar
        primaryLabel={SCT_UI.AGREE_START}
        onPrimary={handleConsentStart}
        primaryDisabled={!consentReady}
        loading={busy}
      />
    );
  } else if (step === STEP.ITEMS) {
    if (paused) {
      body = (
        <>
          {renderTop(kindLabel, true)}
          <h1 className="mg-v2-sct-h1">{SCT_UI.PAUSE_CHILD}</h1>
          <p className="mg-v2-sct-lead">쉬었다가 이어서 작성할 수 있습니다. 지금까지 쓴 내용은 저장됩니다.</p>
        </>
      );
      bar = (
        <SctThumbBar
          primaryLabel={SCT_UI.RESUME}
          onPrimary={() => setPaused(false)}
          showPause={false}
        />
      );
    } else {
      body = (
        <>
          {renderTop(kindLabel, true)}
          {currentPage === 0 && demographicFields.length > 0 ? (
            <section className="mg-v2-sct-demo" aria-label="작성 정보">
              {demographicFields.map((field) => (
                <div className="mg-v2-sct-field" key={field.label}>
                  <label htmlFor={`sct-demo-${field.label}`}>{field.label}</label>
                  <input
                    id={`sct-demo-${field.label}`}
                    type="text"
                    placeholder={field.placeholder || undefined}
                    readOnly
                    aria-readonly="true"
                  />
                </div>
              ))}
            </section>
          ) : null}
          {form?.instructionText && currentPage === 0 ? (
            <p className="mg-v2-sct-lead">
              <SafeText>{form.instructionText}</SafeText>
            </p>
          ) : null}
          <div className="mg-v2-sct-items">
            {pageItems.map((item, idx) => {
              const prev = idx > 0 ? pageItems[idx - 1] : null;
              const showPart = Boolean(item.domainCode)
                && (!prev || prev.domainCode !== item.domainCode);
              const partHeader = showPart
                ? resolveSctPartHeader(item.domainCode, item.domainLabel)
                : '';
              return (
                <SctQuestionItem
                  key={item.formItemId || item.itemNo}
                  item={item}
                  value={answersMap[item.formItemId]}
                  onChange={(next) => updateAnswer(item, next)}
                  showPartHeader={showPart}
                  partHeader={partHeader}
                />
              );
            })}
            <div className="mg-v2-sct-field">
              <MGButton type="button" variant="outline" preventDoubleClick={false} onClick={saveNow}>
                {SCT_UI.SAVE_DRAFT}
              </MGButton>
            </div>
          </div>
        </>
      );
      bar = (
        <SctThumbBar
          primaryLabel={currentPage >= totalPages - 1 ? SCT_UI.SUBMIT : SCT_UI.NEXT}
          onPrimary={goNext}
          secondaryLabel={SCT_UI.PREV}
          onSecondary={goPrev}
          showPause={isChild}
          onPause={async() => {
            await saveNow();
            setPaused(true);
          }}
          loading={busy || navBusy}
        />
      );
    }
  } else if (step === STEP.REVIEW) {
    body = (
      <>
        {renderTop('제출 확인', false)}
        <h1 className="mg-v2-sct-h1">제출 확인</h1>
        <p className="mg-v2-sct-lead">{SCT_UI.SUBMIT_CONFIRM}</p>
        <div className="mg-v2-sct-summary-grid">
          <article>
            <strong>{counts.answered}</strong>
            <span>{SCT_UI.COUNT_ANSWERED}</span>
          </article>
          <article>
            <strong>{counts.na}</strong>
            <span>{SCT_UI.COUNT_NA}</span>
          </article>
          <article>
            <strong>{counts.blank}</strong>
            <span>{SCT_UI.COUNT_BLANK}</span>
          </article>
        </div>
        {counts.blankList.length > 0 ? (
          <section>
            <h2 className="mg-v2-sct-top__title">{SCT_UI.BLANK_LIST_TITLE}</h2>
            <ul className="mg-v2-sct-steps">
              {counts.blankList.map((n) => (
                <li key={n}>
                  <button
                    type="button"
                    className="mg-v2-sct-na-btn"
                    onClick={() => {
                      const idx = items.findIndex((it) => it.itemNo === n);
                      if (idx >= 0) {
                        setPageIndex(Math.floor(idx / perPage));
                        setStep(STEP.ITEMS);
                      }
                    }}
                  >
                    {n}
                    번
                  </button>
                </li>
              ))}
            </ul>
          </section>
        ) : null}
        {verifyError ? (
          <div
            className="mg-v2-sct-alert"
            role="alert"
            data-testid={isVerifyRequiredUi ? SCT_TEST_ID.VERIFY_REQUIRED_ALERT : undefined}
          >
            <SafeText>{verifyError}</SafeText>
            {isVerifyRequiredUi ? (
              <div className="mg-v2-sct-alert__actions">
                <MGButton
                  type="button"
                  variant="primary"
                  preventDoubleClick={false}
                  onClick={goToReVerify}
                  data-testid={SCT_TEST_ID.VERIFY_AGAIN}
                >
                  {SCT_UI.VERIFY_AGAIN}
                </MGButton>
              </div>
            ) : null}
          </div>
        ) : null}
      </>
    );
    bar = (
      <SctThumbBar
        primaryLabel={isVerifyRequiredUi ? SCT_UI.VERIFY_AGAIN : SCT_UI.SUBMIT}
        onPrimary={isVerifyRequiredUi ? goToReVerify : handleSubmit}
        secondaryLabel={SCT_UI.PREV}
        onSecondary={() => setStep(STEP.ITEMS)}
        loading={busy}
      />
    );
  }

  return (
    <div
      ref={rootRef}
      className={appClass}
      data-testid={SCT_TEST_ID.PUBLIC_APP}
    >
      <div className={SCT_CSS.SCROLL}>{body}</div>
      {bar}
    </div>
  );
};

export default SctPublicPage;
