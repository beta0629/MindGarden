/**
 * Step1 지역 로드 실패 시 무한 재요청 없이 안내·수동 재시도만 노출
 */

import React, { useState } from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import '@testing-library/jest-dom';
import Step1BasicInfoProgressive from '../../components/onboarding/Step1BasicInfoProgressive';
import { TRINITY_CONSTANTS } from '../../constants/trinity';
import type { OnboardingFormData } from '../../hooks/useOnboarding';

const EMPTY_FORM: OnboardingFormData = {
  tenantName: '',
  businessType: '',
  regionCode: '',
  brandName: '',
  subdomain: '',
  contactEmail: '',
  contactEmailLocal: '',
  contactEmailDomain: '',
  contactEmailCustomDomain: '',
  contactPhone: '',
  adminPassword: '',
  adminPasswordConfirm: '',
  planId: '',
  paymentMethodToken: '',
  paymentMethodId: '',
  subscriptionId: '',
  businessRegistrationNumber: '',
  representativeName: '',
  openingDate: '',
  businessLandline: '',
  businessAddress: '',
  mailOrderReportNumber: '',
  refundPolicyText: '',
  productPriceGuideText: '',
};

async function clickNext() {
  const next = screen.getByRole('button', { name: '다음 →' });
  await waitFor(() => {
    expect(next).toBeEnabled();
  });
  fireEvent.click(next);
}

describe('Step1 region load failure UX', () => {
  it('does not auto-recall loadRegionCodes while error is set; retry button forces reload', async () => {
    const loadRegionCodes = jest.fn(async () => undefined);

    function Harness() {
      const [formData, setFormData] = useState<OnboardingFormData>(EMPTY_FORM);
      return (
        <Step1BasicInfoProgressive
          formData={formData}
          setFormData={setFormData}
          phoneFormatError={null}
          phoneVerified={false}
          phoneVerificationCode=""
          phoneVerificationSending={false}
          phoneVerificationVerifying={false}
          phoneVerificationTimeLeft={null}
          resendCooldown={0}
          phoneOtpSentMessage={null}
          setPhoneVerified={() => undefined}
          setPhoneVerificationCode={() => undefined}
          setPhoneVerificationTimeLeft={() => undefined}
          setVerificationAttempts={() => undefined}
          sendPhoneVerificationCode={() => undefined}
          verifyPhoneCode={() => undefined}
          resetPhoneVerification={() => undefined}
          validateEmailFormat={() => ({ valid: true })}
          setPhoneFormatError={() => undefined}
          subdomainDuplicateChecked={false}
          subdomainDuplicateChecking={false}
          subdomainDuplicateError={null}
          subdomainPreview={null}
          setSubdomainDuplicateChecked={() => undefined}
          setSubdomainDuplicateError={() => undefined}
          setSubdomainPreview={() => undefined}
          checkSubdomainDuplicate={async () => undefined}
          setError={() => undefined}
          regionCodes={[]}
          regionCodesLoading={false}
          regionCodesError={TRINITY_CONSTANTS.MESSAGES.ERROR_REGION}
          loadRegionCodes={loadRegionCodes}
        />
      );
    }

    render(<Harness />);

    // 마운트 시 에러가 있으면 자동 load 호출 금지
    expect(loadRegionCodes).not.toHaveBeenCalled();

    fireEvent.change(screen.getByPlaceholderText('회사명 또는 상호를 입력하세요'), {
      target: { value: '테스트회사' },
    });
    await clickNext();

    // 브랜드명(선택) 건너뛰기 → 지역 필드
    await clickNext();

    await waitFor(() => {
      expect(screen.getByText('지역')).toBeInTheDocument();
    });

    expect(screen.getAllByText(TRINITY_CONSTANTS.MESSAGES.ERROR_REGION).length).toBeGreaterThan(0);
    expect(loadRegionCodes).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole('button', { name: TRINITY_CONSTANTS.MESSAGES.RETRY }));
    expect(loadRegionCodes).toHaveBeenCalledTimes(1);
    expect(loadRegionCodes).toHaveBeenCalledWith({ force: true });
  });
});
