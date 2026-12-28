/**
 * PackageOptionInlineLabel — 패키지명(ellipsis) + 회기·가격 메타를 한 줄로 표시.
 * 글자 수 truncate 없이 CSS text-overflow 만 사용한다.
 *
 * @author CoreSolution
 * @since 2026-12-28
 */

import React from 'react';
import PropTypes from 'prop-types';
import SafeText from './SafeText';
import './PackageOptionInlineLabel.css';

const INLINE_LABEL_CLASS = 'mg-v2-package-option-inline';

/**
 * @param {object} props
 * @param {unknown} props.name
 * @param {string} [props.meta]
 * @param {string} [props.className]
 */
const PackageOptionInlineLabel = ({ name, meta = '', className = '' }) => {
  const hasMeta = meta != null && String(meta).trim() !== '';
  const wrapperClass = [INLINE_LABEL_CLASS, className].filter(Boolean).join(' ');

  return (
    <span className={wrapperClass}>
      <SafeText className={`${INLINE_LABEL_CLASS}__name`} tag="span">
        {name}
      </SafeText>
      {hasMeta ? (
        <>
          {' '}
          <span className={`${INLINE_LABEL_CLASS}__meta`}>{meta}</span>
        </>
      ) : null}
    </span>
  );
};

PackageOptionInlineLabel.propTypes = {
  name: PropTypes.node,
  meta: PropTypes.string,
  className: PropTypes.string
};

export default PackageOptionInlineLabel;
