/**
 * Side Peek — 패키지 회기 배분 현황(상담사별 배정·진행·남음). 배분 전이면 렌더하지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-16
 */

import React, { useEffect, useState } from 'react';
import PropTypes from 'prop-types';
import StandardizedApi from '../../../../../utils/standardizedApi';
import { API_ENDPOINTS } from '../../../../../constants/apiEndpoints';
import { PACKAGE_SESSION_ALLOCATION_UI as UI } from '../../../../../constants/packageSessionAllocation';
import { toDisplayString, toSafeNumber } from '../../../../../utils/safeDisplay';

const PackageSessionAllocationFact = ({ mappingId, refreshKey }) => {
  const [info, setInfo] = useState(null);

  useEffect(() => {
    let cancelled = false;
    if (mappingId == null) {
      setInfo(null);
      return undefined;
    }
    Promise.resolve()
      .then(() => StandardizedApi.get(API_ENDPOINTS.ADMIN.MAPPINGS.SESSION_ALLOCATIONS(mappingId)))
      .then((res) => {
        if (!cancelled) {
          setInfo(res?.data ?? res ?? null);
        }
      })
      .catch(() => {
        if (!cancelled) {
          setInfo(null);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [mappingId, refreshKey]);

  const items = Array.isArray(info?.allocations) ? info.allocations : [];
  if (!info?.allocated || items.length === 0) {
    return null;
  }
  return (
    <div className="integrated-schedule-side-peek-stub__fact" data-testid="side-peek-session-allocation">
      <dt>{UI.PEEK_LABEL}</dt>
      <dd>
        <ul className="integrated-schedule-side-peek-stub__allocation-list">
          {items.map((item) => (
            <li key={item.consultantId}>
              {toDisplayString(item.consultantName, '상담사')}
              {' · '}
              {toSafeNumber(item.assignedSessions, 0)}
              {UI.SESSIONS_SUFFIX}
              {' ('}
              {UI.USED_PREFIX}
              {' '}
              {toSafeNumber(item.usedSessions, 0)}
              {' · '}
              {UI.LEFT_PREFIX}
              {' '}
              {toSafeNumber(item.remainingSessions, 0)}
              {')'}
            </li>
          ))}
        </ul>
      </dd>
    </div>
  );
};

PackageSessionAllocationFact.propTypes = {
  mappingId: PropTypes.oneOfType([PropTypes.number, PropTypes.string]),
  refreshKey: PropTypes.oneOfType([PropTypes.number, PropTypes.string])
};

PackageSessionAllocationFact.defaultProps = {
  mappingId: null,
  refreshKey: null
};

export default PackageSessionAllocationFact;
