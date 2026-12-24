/**
 * PackageScrollArea — 패키지 선택 모달의 단일 스크롤 영역
 * 아래에 내용이 더 있으면 하단 페이드를 표시한다.
 *
 * @author CoreSolution
 * @since 2026-12-24
 */

import React, { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import PropTypes from 'prop-types';
import './PackagePicker.css';

const BLOCK = 'mg-v2-package-scroll';
const SCROLL_END_TOLERANCE_PX = 1;

/**
 * @param {object} props
 * @param {React.ReactNode} props.children
 * @param {{current: HTMLElement|null}} props.anchorRef 검색 시 상단으로 맞출 요소
 * @param {string} props.revealKey 값이 있고 바뀔 때마다 anchor 를 상단으로 스크롤
 */
const PackageScrollArea = ({ children, anchorRef, revealKey }) => {
  const scrollRef = useRef(null);
  const contentRef = useRef(null);
  const [hasMoreBelow, setHasMoreBelow] = useState(false);

  const updateIndicator = useCallback(() => {
    const element = scrollRef.current;
    if (!element) {
      return;
    }
    const remaining = element.scrollHeight - element.clientHeight - element.scrollTop;
    setHasMoreBelow(remaining > SCROLL_END_TOLERANCE_PX);
  }, []);

  useLayoutEffect(() => {
    const element = scrollRef.current;
    const anchor = anchorRef.current;
    if (!revealKey || !element || !anchor) {
      return;
    }
    element.scrollTop += anchor.getBoundingClientRect().top - element.getBoundingClientRect().top;
  }, [revealKey, anchorRef]);

  useEffect(() => {
    updateIndicator();
  });

  useEffect(() => {
    if (typeof ResizeObserver === 'undefined') {
      return undefined;
    }
    const observer = new ResizeObserver(updateIndicator);
    observer.observe(scrollRef.current);
    observer.observe(contentRef.current);
    return () => observer.disconnect();
  }, [updateIndicator]);

  return (
    <div className={hasMoreBelow ? `${BLOCK} ${BLOCK}--more` : BLOCK}>
      <div ref={scrollRef} className={`${BLOCK}__viewport`} onScroll={updateIndicator}>
        <div ref={contentRef}>{children}</div>
      </div>
    </div>
  );
};

PackageScrollArea.propTypes = {
  children: PropTypes.node.isRequired,
  anchorRef: PropTypes.shape({ current: PropTypes.instanceOf(Element) }).isRequired,
  revealKey: PropTypes.string.isRequired
};

export default PackageScrollArea;
