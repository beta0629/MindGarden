import React, { useState, useEffect, useRef } from 'react';
import { Package2, DollarSign, Calendar, AlertCircle, User, CalendarDays } from 'lucide-react';
import notificationManager from '../../utils/notification';
import csrfTokenManager from '../../utils/csrfTokenManager';
import UnifiedModal from '../common/modals/UnifiedModal';
import { ActionButton, StatusBadge } from '../common';
import { toPackageOption, buildCombinedPackageName, parseCombinedPackageName } from '../../utils/packagePricing';
import { isMonthlySubscription } from '../../utils/monthlySubscription';
import { PACKAGE_USAGE_TYPE_LABELS } from '../../constants/monthlySubscription';
import {
  validateRemainingAgainstTotal,
  validateTotalSessionsAgainstUsed
} from '../../utils/mappingSessionCountInvariant';
import PackageOptionCard from './mapping-management/PackageOptionCard';
import PackageScrollArea from './mapping-management/PackageScrollArea';
import PackageSearchField from './mapping-management/PackageSearchField';
import { filterPackagesByName } from './mapping-management/packageSearch';
import './MappingEditModal.css';
import { useTranslation } from 'react-i18next';

const PACKAGE_META_PLACEHOLDER = '-';
const formatSessions = (sessions) =>
  sessions == null ? `${PACKAGE_META_PLACEHOLDER}회기` : `${sessions}회기`;
const formatPrice = (price) =>
  price == null ? `${PACKAGE_META_PLACEHOLDER}원` : `${Number(price).toLocaleString()}원`;

/**
 * 매칭 수정 모달 컴포넌트
 * - 매칭의 패키지명, 가격, 총 회기 수를 수정할 수 있음
 * - ERP 연동을 통한 자동 업데이트
 * - B0KlA 카드, 섹션 구분, 악센트 바, 금액·회기 강조 적용
 *
 * @author Core Solution
 * @version 1.0.0
 * @since 2024-12-19
 * @updated 2025-02-22 - B0KlA 디자인 시스템 적용, 누락 정보 추가
 */
const MappingEditModal = ({ isOpen, onClose, mapping, onSuccess }) => {
  const { t } = useTranslation();
  const { t: tAdmin } = useTranslation('admin');
  const [formData, setFormData] = useState({
    packageName: '',
    packagePrice: '',
    originalPrice: '',
    discountRate: '',
    totalSessions: ''
  });
  const [packageOptions, setPackageOptions] = useState([]);
  const [loading, setLoading] = useState(false);
  const [errors, setErrors] = useState({});
  const [searchQuery, setSearchQuery] = useState('');
  const packageSectionRef = useRef(null);

  useEffect(() => {
    if (!isOpen) {
      setSearchQuery('');
    }
  }, [isOpen]);

  const formatDate = (dateString) => {
    if (!dateString) return '-';
    try {
      return new Date(dateString).toLocaleDateString('ko-KR', {
        year: 'numeric',
        month: '2-digit',
        day: '2-digit'
      });
    } catch {
      return dateString;
    }
  };

  const [currentPackageIds, setCurrentPackageIds] = useState([]);
  const [selectedPackageIds, setSelectedPackageIds] = useState([]);

  const buildPackageAriaLabel = (pkgLabel, isCurrent, isSelected) => {
    let statusKey = null;
    if (isCurrent && isSelected) {
      statusKey = 'mapping.pendingPackage.modal.ariaStatusCurrentSelected';
    } else if (isCurrent) {
      statusKey = 'mapping.pendingPackage.modal.ariaStatusCurrent';
    } else if (isSelected) {
      statusKey = 'mapping.pendingPackage.modal.ariaStatusPendingChange';
    }
    if (!statusKey) {
      return pkgLabel;
    }
    return `${pkgLabel}, ${tAdmin(statusKey)}`;
  };

  // 매칭 데이터가 변경될 때 폼 초기화
  useEffect(() => {
    if (mapping && isOpen) {
      setFormData({
        packageName: mapping.packageName || '',
        packagePrice: mapping.packagePrice ?? '',
        originalPrice: mapping.packagePrice ?? '',
        discountRate: '',
        // 0회기는 유효값 — || 는 0을 ''로 치환하므로 ?? 사용
        totalSessions: mapping.totalSessions ?? ''
      });
      setCurrentPackageIds([]);
      setSelectedPackageIds([]);
      setErrors({});
    }
  }, [mapping, isOpen]);

  // 패키지 옵션 로드
  useEffect(() => {
    if (isOpen) {
      loadPackageOptions();
    }
  }, [isOpen]);

  /**
   * 패키지 옵션 로드
   * - 공통코드(CONSULTATION_PACKAGE)의 extraData(JSON) 를 그대로 신뢰한다.
   *   codeValue 패턴 추론·하드코딩 폴백 금지 (패키지 관리 페이지와 동일 소스).
   */
  const loadPackageOptions = async() => {
    try {
      const { getTenantCodes } = await import('../../utils/commonCodeApi');
      const codes = await getTenantCodes('CONSULTATION_PACKAGE');

      const options = (codes || [])
        .map(toPackageOption)
        .filter(opt => opt.value)
        .sort((a, b) => {
          if (a.sortOrder == null && b.sortOrder == null) return 0;
          if (a.sortOrder == null) return 1;
          if (b.sortOrder == null) return -1;
          return a.sortOrder - b.sortOrder;
        });

      setPackageOptions(options);
    } catch (error) {
      console.error('패키지 옵션 로드 실패:', error);
      notificationManager.show('패키지 옵션을 불러오는데 실패했습니다.', 'error');
    }
  };

  /**
   * 패키지 카드 클릭 처리 (다중 선택 지원)
   */
  const handlePackageSelect = (pkg) => {
    let newSelectedIds;
    if (selectedPackageIds.includes(pkg.value)) {
      newSelectedIds = selectedPackageIds.filter(id => id !== pkg.value);
    } else {
      newSelectedIds = [...selectedPackageIds, pkg.value];
    }
    
    setSelectedPackageIds(newSelectedIds);

    const selectedPkgs = packageOptions.filter(p => newSelectedIds.includes(p.value));
    const totalSessions = selectedPkgs.reduce((sum, p) => sum + (p.sessions || 0), 0);
    const packagePrice = selectedPkgs.reduce((sum, p) => sum + (p.price || 0), 0);
    const packageName = selectedPkgs.length > 0 ? buildCombinedPackageName(selectedPkgs.map(p => p.label)) : '';

    setFormData({
      packageName,
      packagePrice: packagePrice,
      originalPrice: packagePrice,
      discountRate: '',
      totalSessions: totalSessions
    });

    if (errors.packageName && newSelectedIds.length > 0) {
      setErrors(prev => ({ ...prev, packageName: '' }));
    }
  };

  /**
   * 폼 유효성 검사 — 총 회기 >= 사용 회기(BE MappingSessionCountInvariant 와 동일).
   */
  const validateForm = () => {
    const newErrors = {};

    if (!formData.packageName.trim()) {
      newErrors.packageName = '패키지를 선택해주세요.';
    }
    // 0원·0회기는 유효값 — null/undefined/''/NaN 만 미준비로 본다
    const priceMissing = formData.packagePrice === '' || formData.packagePrice == null
      || Number.isNaN(Number(formData.packagePrice));
    const sessionsMissing = formData.totalSessions === '' || formData.totalSessions == null
      || Number.isNaN(Number(formData.totalSessions));
    if (formData.packageName && (priceMissing || sessionsMissing)) {
      newErrors.packageName = '패키지 정보를 불러오는 중입니다. 잠시 후 다시 시도해주세요.';
    }

    const totalAgainstUsedError = validateTotalSessionsAgainstUsed(
      formData.totalSessions,
      mapping?.usedSessions
    );
    if (totalAgainstUsedError) {
      newErrors.totalSessions = totalAgainstUsedError;
    }

    // formData 에 remainingSessions 가 있는 경우(향후 확장) — remaining SSOT, used 는 서버 파생
    if (Object.prototype.hasOwnProperty.call(formData, 'remainingSessions')
        && formData.remainingSessions !== ''
        && formData.remainingSessions != null) {
      const remError = validateRemainingAgainstTotal(
        formData.totalSessions,
        formData.remainingSessions
      );
      if (remError) {
        newErrors.remainingSessions = remError;
      }
    }

    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  };

  /**
   * 매칭 수정 처리
   */
  const handleSubmit = async(e) => {
    e.preventDefault();

    if (!validateForm()) return;

    setLoading(true);

    try {
      const response = await csrfTokenManager.put(`/api/v1/admin/mappings/${mapping.id}`, {
        packageName: formData.packageName,
        packagePrice: Number.parseFloat(formData.packagePrice),
        totalSessions: Number.parseInt(formData.totalSessions, 10)
      });

      const result = await response.json();

      if (result.success) {
        notificationManager.show(result.message || '배정 정보가 성공적으로 수정되었습니다.', 'success');
        onSuccess && onSuccess(result.data);
        onClose();
      } else {
        notificationManager.show(result.message || '배정 수정에 실패했습니다.', 'error');
      }
    } catch (error) {
      console.error('매칭 수정 실패:', error);
      notificationManager.show('배정 수정 중 오류가 발생했습니다.', 'error');
    } finally {
      setLoading(false);
    }
  };

  /**
   * 모달 닫기
   */
  const handleClose = () => {
    if (!loading) {
      setFormData({ packageName: '', packagePrice: '', originalPrice: '', discountRate: '', totalSessions: '' });
      setCurrentPackageIds([]);
      setSelectedPackageIds([]);
      setErrors({});
      setSearchQuery('');
      onClose();
    }
  };

  // 패키지 옵션 로드 완료 또는 매칭 변경 시 기존/현재 패키지 ID 추론 (current는 토글과 분리)
  useEffect(() => {
    if (mapping?.packageName && packageOptions.length > 0) {
      const parts = parseCombinedPackageName(mapping.packageName);
      const inferredIds = packageOptions
        .filter(p => parts.includes(p.label.trim()) || mapping.packageName === p.label)
        .map(p => p.value);
      if (inferredIds.length > 0) {
        setCurrentPackageIds(inferredIds);
        setSelectedPackageIds(inferredIds);
      }
    }
  }, [mapping, packageOptions]);


  if (!isOpen || !mapping) {
    return null;
  }

  const filteredPackageOptions = filterPackagesByName(packageOptions, searchQuery);
  const isSearchEmpty = packageOptions.length > 0 && filteredPackageOptions.length === 0;

  return (
    <UnifiedModal
      isOpen={isOpen}
      onClose={handleClose}
      title="배정 정보 수정"
      size="medium"
      className="mg-v2-ad-b0kla"
      backdropClick
      showCloseButton
      loading={loading}
      actions={
        <>
          <ActionButton
            variant="secondary"
            onClick={handleClose}
            disabled={loading}
          >
            {t('admin.actions.cancel')}
          </ActionButton>
          <ActionButton
            variant="primary"
            onClick={handleSubmit}
            disabled={loading}
          >
            수정 완료
          </ActionButton>
        </>
      }
    >
      <div className="mg-v2-modal-body mg-v2-mapping-edit-modal mg-v2-package-picker">
        <PackageSearchField
          value={searchQuery}
          onChange={setSearchQuery}
          placeholder={tAdmin('mapping.pendingPackage.modal.searchPlaceholder')}
          clearLabel={tAdmin('mapping.pendingPackage.modal.searchClear')}
          clearAriaLabel={tAdmin('mapping.pendingPackage.modal.searchClearAria')}
        />
        <PackageScrollArea anchorRef={packageSectionRef} revealKey={searchQuery.trim()}>
          {/* 현재 매칭 정보 섹션 - B0KlA 카드, 섹션 제목, 악센트 바 */}
          <section className="mg-v2-ad-b0kla__card mg-v2-mapping-edit-modal__section">
            <h3 className="mg-v2-ad-b0kla__section-title">
              <Package2 size={18} className="mg-v2-mapping-edit-modal__section-title-icon" />
              현재 배정 정보
            </h3>
            <div className="mg-v2-info-grid">
              <div className="mg-v2-info-row">
                <span className="mg-v2-info-label"><User size={14} className="mg-v2-mapping-edit-modal__section-title-icon" />{t('admin.labels.consultant')}</span>
                <span className="mg-v2-info-value">{mapping.consultantName || '-'}</span>
              </div>
              <div className="mg-v2-info-row">
                <span className="mg-v2-info-label"><User size={14} className="mg-v2-mapping-edit-modal__section-title-icon" />{t('admin.labels.client')}</span>
                <span className="mg-v2-info-value">{mapping.clientName || '-'}</span>
              </div>
              <div className="mg-v2-info-row">
                <span className="mg-v2-info-label">{t('admin.labels.status')}</span>
                <span>
                  <StatusBadge status={mapping?.status} />
                </span>
              </div>
              <div className="mg-v2-info-row">
                <span className="mg-v2-info-label">패키지</span>
                <span className="mg-v2-info-value">
                  {mapping.packageName ? (
                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 'var(--spacing-xs)' }}>
                      {parseCombinedPackageName(mapping.packageName).map((pkg, idx) => (
                        <span key={idx} className="mg-v2-chip mg-v2-chip--neutral" style={{ fontSize: 'var(--font-size-sm)', padding: 'var(--spacing-xxs) var(--spacing-sm)' }}>
                          {pkg}
                        </span>
                      ))}
                    </div>
                  ) : '-'}
                </span>
              </div>
              <div className="mg-v2-info-row">
                <span className="mg-v2-info-label"><DollarSign size={14} className="mg-v2-mapping-edit-modal__section-title-icon" />금액</span>
                <span className="mg-v2-mapping-edit-modal__value-emphasis">
                  {mapping.packagePrice == null ? '-' : `${Number(mapping.packagePrice).toLocaleString()}원`}
                </span>
              </div>
              <div className="mg-v2-info-row">
                <span className="mg-v2-info-label"><Calendar size={14} className="mg-v2-mapping-edit-modal__section-title-icon" />회기수</span>
                <span className="mg-v2-mapping-edit-modal__value-emphasis">
                  {mapping.totalSessions == null ? '-' : `${mapping.totalSessions}회기`}
                </span>
              </div>
              <div className="mg-v2-info-row">
                <span className="mg-v2-info-label"><CalendarDays size={14} className="mg-v2-mapping-edit-modal__section-title-icon" />시작일</span>
                <span className="mg-v2-info-value">
                  {formatDate(mapping.startDate || mapping.createdAt)}
                </span>
              </div>
            </div>
          </section>

          <form onSubmit={handleSubmit}>
            {/* 패키지 선택 - 카드형, 선택 시 좌측 악센트 */}
            <section ref={packageSectionRef} className="mg-v2-ad-b0kla__card mg-v2-mapping-edit-modal__section">
              <h3 className="mg-v2-ad-b0kla__section-title">
              <Package2 size={18} className="mg-v2-mapping-edit-modal__section-title-icon" />
              패키지 변경
            </h3>
              {isSearchEmpty && (
                <p className="mg-v2-form-help" role="status">
                  {tAdmin('mapping.pendingPackage.modal.searchEmpty')}
                </p>
              )}
              <div className="mg-v2-mapping-edit-modal__package-grid">
                {filteredPackageOptions.map(pkg => {
                  const isCurrent = currentPackageIds.includes(pkg.value);
                  const isSelected = selectedPackageIds.includes(pkg.value);
                  return (
                    <PackageOptionCard
                      key={pkg.value}
                      id={pkg.value}
                      label={pkg.label}
                      meta={`${isMonthlySubscription(pkg)
                        ? PACKAGE_USAGE_TYPE_LABELS[pkg.usageType]
                        : formatSessions(pkg.sessions)} · ${formatPrice(pkg.price)}`}
                      isCurrent={isCurrent}
                      isSelected={isSelected}
                      badgeCurrentLabel={tAdmin('mapping.pendingPackage.modal.badgeCurrent')}
                      badgePendingChangeLabel={tAdmin('mapping.pendingPackage.modal.badgePendingChange')}
                      ariaLabel={buildPackageAriaLabel(pkg.label, isCurrent, isSelected)}
                      onClick={() => handlePackageSelect(pkg)}
                      disabled={loading}
                    />
                  );
                })}
              </div>
              {errors.packageName && (
                <span className="mg-v2-form-error">{errors.packageName}</span>
              )}
            </section>

            {/* 선택된 패키지 요약 - 금액·회기수 강조 */}
            {(formData.packageName && (formData.packagePrice !== '' || formData.totalSessions !== '')) && (
              <section className="mg-v2-ad-b0kla__card mg-v2-ad-b0kla__card-accent mg-v2-mapping-edit-modal__section mg-v2-mapping-edit-modal__change-summary">
                <h4 className="mg-v2-ad-b0kla__section-title mg-v2-mapping-edit-modal__change-summary-title">
                  변경 예정
                </h4>
                <div className="mg-v2-info-grid">
                  <div className="mg-v2-info-row">
                    <span className="mg-v2-info-label">패키지 가격</span>
                    <span className="mg-v2-mapping-edit-modal__value-emphasis">
                      {Number(formData.packagePrice || 0).toLocaleString()}원
                    </span>
                  </div>
                  <div className="mg-v2-info-row">
                    <span className="mg-v2-info-label">총 회기 수</span>
                    <span className="mg-v2-mapping-edit-modal__value-emphasis">
                      {formData.totalSessions}회기
                    </span>
                  </div>
                </div>
                {errors.totalSessions && (
                  <span className="mg-v2-form-error">{errors.totalSessions}</span>
                )}
                {errors.remainingSessions && (
                  <span className="mg-v2-form-error">{errors.remainingSessions}</span>
                )}
                <div className="mg-v2-form-help">
                  패키지 선택 시 자동으로 설정됩니다
                </div>
              </section>
            )}

            {/* 주의사항 */}
            <div className="mg-v2-alert mg-v2-alert--warning mg-v2-mapping-edit-modal__alert">
              <AlertCircle size={20} className="mg-v2-section-title-icon" />
              <div>
                <strong>주의사항:</strong>
                <ul>
                  <li>배정 정보 수정 시 ERP 시스템의 모든 관련 데이터가 자동으로 업데이트됩니다.</li>
                  <li>회기 수 변경 시 남은 회기 수와 사용된 회기 수가 재계산됩니다.</li>
                  <li>가격 변경 시 회계 데이터가 자동으로 반영됩니다.</li>
                </ul>
              </div>
            </div>
          </form>
        </PackageScrollArea>
      </div>
    </UnifiedModal>
  );
};

export default MappingEditModal;
