/**
 * PackageOptionInlineLabel — 패키지명(ellipsis) + 회기·가격 메타를 한 줄로 표시.
 * 글자 수 truncate 없이 CSS text-overflow 만 사용한다.
 * 칸이 메타보다 좁으면 전체 문구를 한 단위로 말줄임한다.
 *
 * @author CoreSolution
 * @since 2026-12-28
 */

import React, { useLayoutEffect, useRef, useState } from 'react';
import PropTypes from 'prop-types';
import SafeText from './SafeText';
import { toDisplayString } from '../../utils/safeDisplay';
import './PackageOptionInlineLabel.css';

const INLINE_LABEL_CLASS = 'mg-v2-package-option-inline';
const META_LEADING_SPACE = ' ';

/**
 * @param {object} props
 * @param {unknown} props.name
 * @param {string} [props.meta]
 * @param {string} [props.className]
 */
const PackageOptionInlineLabel = ({ name, meta = '', className = '' }) => {
  const wrapperRef = useRef(null);
  const metaRef = useRef(null);
  const metaWidthRef = useRef(0);
  const [collapseAll, setCollapseAll] = useState(false);
  const hasMeta = meta != null && String(meta).trim() !== '';
  const metaText = hasMeta ? `${META_LEADING_SPACE}${String(meta).trim()}` : '';
  const wrapperClass = [
    INLINE_LABEL_CLASS,
    collapseAll ? `${INLINE_LABEL_CLASS}--collapsed` : '',
    className
  ].filter(Boolean).join(' ');

  useLayoutEffect(() => {
    const wrapper = wrapperRef.current;
    if (!wrapper) {
      return undefined;
    }

    const measure = () => {
      if (!hasMeta) {
        metaWidthRef.current = 0;
        setCollapseAll(false);
        return;
      }
      const metaEl = metaRef.current;
      if (metaEl) {
        metaWidthRef.current = metaEl.scrollWidth;
      }
      const metaWidth = metaWidthRef.current;
      const shouldCollapse = metaWidth > 0 && wrapper.clientWidth < metaWidth;
      setCollapseAll((prev) => (prev === shouldCollapse ? prev : shouldCollapse));
    };

    measure();

    if (typeof ResizeObserver === 'undefined') {
      return undefined;
    }
    const observer = new ResizeObserver(measure);
    observer.observe(wrapper);
    return () => observer.disconnect();
  }, [hasMeta, meta, name, collapseAll]);

  if (collapseAll && hasMeta) {
    return (
      <span ref={wrapperRef} className={wrapperClass}>
        <span className={`${INLINE_LABEL_CLASS}__full`}>
          {toDisplayString(name)}
          {metaText}
        </span>
      </span>
    );
  }

  return (
    <span ref={wrapperRef} className={wrapperClass}>
      <SafeText className={`${INLINE_LABEL_CLASS}__name`} tag="span">
        {name}
      </SafeText>
      {hasMeta ? (
        <span ref={metaRef} className={`${INLINE_LABEL_CLASS}__meta`}>
          {metaText}
        </span>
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
