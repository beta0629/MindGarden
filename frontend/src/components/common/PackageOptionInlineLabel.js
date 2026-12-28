/**
 * PackageOptionInlineLabel — 패키지명(ellipsis) + 회기·가격 메타를 한 줄로 표시.
 * 글자 수 truncate 없이 CSS text-overflow 만 사용한다.
 * 칸이 메타보다 좁으면 전체 문구를 한 단위로 말줄임한다.
 * 매핑 생성 모달 패키지 그리드가 두 줄 전환 폭이면 collapse를 쓰지 않는다.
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
const MAPPING_PACKAGE_SELECT_SELECTOR = '.mg-v2-mapping-creation-modal__package-select';
/** 그리드 min 트랙과 동일. 컨테이너 content 폭이 이 값 미만이면 두 줄 레이아웃. */
const PACKAGE_GRID_STACK_CONTENT_MAX_PX = 240;

/**
 * 매핑 생성 모달 패키지 그리드가 두 줄 전환 폭이면 collapse를 끈다.
 * @param {HTMLElement|null} wrapper
 * @returns {boolean}
 */
const isStackedMappingPackageGrid = (wrapper) => {
  if (!wrapper || typeof wrapper.closest !== 'function') {
    return false;
  }
  const grid = wrapper.closest(MAPPING_PACKAGE_SELECT_SELECTOR);
  if (!grid) {
    return false;
  }
  const style = window.getComputedStyle(grid);
  const paddingLeft = parseFloat(style.paddingLeft) || 0;
  const paddingRight = parseFloat(style.paddingRight) || 0;
  const contentWidth = grid.clientWidth - paddingLeft - paddingRight;
  return contentWidth < PACKAGE_GRID_STACK_CONTENT_MAX_PX;
};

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
  const hasMetaRef = useRef(false);
  const measureRef = useRef(() => {});
  const prevMetaRef = useRef(meta);
  const prevNameRef = useRef(name);
  const prevHasMetaRef = useRef(null);
  const [collapseAll, setCollapseAll] = useState(false);
  const hasMeta = meta != null && String(meta).trim() !== '';
  hasMetaRef.current = hasMeta;
  const metaText = hasMeta ? String(meta).trim() : '';
  const nameText = toDisplayString(name);
  const wrapperClass = [
    INLINE_LABEL_CLASS,
    collapseAll ? `${INLINE_LABEL_CLASS}--collapsed` : '',
    className
  ].filter(Boolean).join(' ');

  measureRef.current = () => {
    const wrapper = wrapperRef.current;
    if (!wrapper) {
      return;
    }
    if (!hasMetaRef.current) {
      metaWidthRef.current = 0;
      setCollapseAll((prev) => (prev === false ? prev : false));
      return;
    }
    if (isStackedMappingPackageGrid(wrapper)) {
      setCollapseAll((prev) => (prev === false ? prev : false));
      return;
    }
    const metaEl = metaRef.current;
    if (metaEl) {
      metaWidthRef.current = metaEl.scrollWidth;
    } else if (metaWidthRef.current <= 0) {
      // collapsed 상태에서 폭이 없으면 펼쳐 다음 layout에서 재측정
      setCollapseAll((prev) => (prev === false ? prev : false));
      return;
    }
    const metaWidth = metaWidthRef.current;
    const shouldCollapse = metaWidth > 0 && wrapper.clientWidth < metaWidth;
    setCollapseAll((prev) => (prev === shouldCollapse ? prev : shouldCollapse));
  };

  useLayoutEffect(() => {
    const contentChanged = prevMetaRef.current !== meta
      || prevNameRef.current !== name
      || prevHasMetaRef.current !== hasMeta;
    prevMetaRef.current = meta;
    prevNameRef.current = name;
    prevHasMetaRef.current = hasMeta;

    // name/meta 변경 + collapsed 이면 메타 노드가 없으므로 한 프레임 펼쳐 재측정
    if (contentChanged && hasMeta && !metaRef.current) {
      metaWidthRef.current = 0;
      setCollapseAll(false);
    } else {
      measureRef.current();
    }

    const wrapper = wrapperRef.current;
    if (!wrapper || typeof ResizeObserver === 'undefined') {
      return undefined;
    }
    const observer = new ResizeObserver(() => {
      measureRef.current();
    });
    observer.observe(wrapper);
    return () => observer.disconnect();
  }, [hasMeta, meta, name]);

  // collapse 토글 이후에도 측정. collapseAll 은 ResizeObserver effect deps에 넣지 않는다.
  useLayoutEffect(() => {
    measureRef.current();
  });

  if (collapseAll && hasMeta) {
    return (
      <span ref={wrapperRef} className={wrapperClass}>
        <span className={`${INLINE_LABEL_CLASS}__full`}>
          {`${nameText} ${metaText}`}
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
