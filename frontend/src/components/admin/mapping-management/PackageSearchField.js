/**
 * PackageSearchField — 패키지 선택 모달의 패키지명 검색 입력 + 초기화
 *
 * @author CoreSolution
 * @since 2026-12-24
 */

import React from 'react';
import PropTypes from 'prop-types';
import { Search } from 'lucide-react';
import MGButton from '../../common/MGButton';
import './PackagePicker.css';

const BLOCK = 'mg-v2-package-search';
const SEARCH_ICON_SIZE = 16;

const PackageSearchField = ({ value, onChange, placeholder, clearLabel, clearAriaLabel }) => (
  <div className={BLOCK} role="search">
    <span className={`${BLOCK}__icon`} aria-hidden="true">
      <Search size={SEARCH_ICON_SIZE} />
    </span>
    <input
      type="search"
      className={`${BLOCK}__input`}
      value={value}
      onChange={(event) => onChange(event.target.value)}
      placeholder={placeholder}
      aria-label={placeholder}
      autoComplete="off"
    />
    {value && (
      <MGButton
        type="button"
        variant="outline"
        className={`${BLOCK}__clear`}
        onClick={() => onChange('')}
        preventDoubleClick={false}
        aria-label={clearAriaLabel}
      >
        {clearLabel}
      </MGButton>
    )}
  </div>
);

PackageSearchField.propTypes = {
  value: PropTypes.string.isRequired,
  onChange: PropTypes.func.isRequired,
  placeholder: PropTypes.string.isRequired,
  clearLabel: PropTypes.string.isRequired,
  clearAriaLabel: PropTypes.string.isRequired
};

export default PackageSearchField;
