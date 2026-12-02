/**
 * 관리자 제출 응답 — Part/영역 헤더 그룹핑
 *
 * @author MindGarden
 * @since 2026-12-02
 */

import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import SctClientQuestionnairePanel from '../SctClientQuestionnairePanel';
import { SCT_TEST_ID, SCT_UI } from '../../../../constants/sctOnline';
import {
  fetchSctClientInvitations,
  fetchSctInvitation,
  fetchSctSettings
} from '../../../../utils/sctApi';

jest.mock('../../../../hooks/useSctFeatureEnabled', () => ({
  __esModule: true,
  default: () => ({ enabled: true, loading: false, refresh: jest.fn() })
}));

jest.mock('../../../../contexts/SessionContext', () => {
  const ReactActual = require('react');
  const SessionContext = ReactActual.createContext({
    user: { role: 'ADMIN' },
    setModalOpen: jest.fn()
  });
  return {
    __esModule: true,
    SessionContext,
    useSession: () => ({ user: { role: 'ADMIN' }, setModalOpen: jest.fn() })
  };
});

jest.mock('../../../../utils/sctApi', () => ({
  fetchSctClientInvitations: jest.fn(),
  fetchSctInvitation: jest.fn(),
  fetchSctSettings: jest.fn(),
  cancelSctInvitation: jest.fn(),
  destroySctInvitation: jest.fn(),
  reissueSctInviteLink: jest.fn()
}));

jest.mock('../../../../utils/notification', () => ({
  __esModule: true,
  default: { show: jest.fn(), success: jest.fn() }
}));

jest.mock('../SctSendSheet', () => () => null);

jest.mock('../../../common/modals/UnifiedModal', () => ({
  __esModule: true,
  default: ({ isOpen, children, actions }) => (isOpen ? (
    <div data-testid="unified-modal">
      <div>{children}</div>
      <div>{actions}</div>
    </div>
  ) : null)
}));

describe('SctClientQuestionnairePanel answers domain headers', () => {
  beforeEach(() => {
    fetchSctSettings.mockResolvedValue({});
    fetchSctClientInvitations.mockResolvedValue([
      {
        id: 11,
        formType: 'ISCT-S50',
        status: 'SUBMITTED',
        managementNo: 'SCT-000011'
      }
    ]);
    fetchSctInvitation.mockResolvedValue({
      id: 11,
      formType: 'ISCT-S50',
      managementNo: 'SCT-000011',
      answers: [
        {
          formItemId: 1,
          itemNo: 1,
          promptText: '나는',
          answerText: '괜찮다',
          domainCode: 'PART_1',
          domainLabel: '자기개념'
        },
        {
          formItemId: 2,
          itemNo: 11,
          promptText: '가족은',
          answerText: '소중하다',
          domainCode: 'PART_2',
          domainLabel: '가족'
        }
      ]
    });
  });

  it('groups submitted answers under Part headers', async() => {
    render(<SctClientQuestionnairePanel client={{ id: 9, name: '테스트' }} />);
    const openBtn = await screen.findByRole('button', { name: '열람' });
    fireEvent.click(openBtn);
    await waitFor(() => {
      expect(screen.getByText('제출 응답')).toBeInTheDocument();
    });
    const domains = screen.getAllByTestId(SCT_TEST_ID.ADMIN_ANSWER_DOMAIN);
    expect(domains).toHaveLength(2);
    expect(screen.getByText('Part 1 · 자기개념')).toBeInTheDocument();
    expect(screen.getByText('Part 2 · 가족')).toBeInTheDocument();
    expect(screen.getByText('괜찮다')).toBeInTheDocument();
    expect(screen.queryByText(SCT_UI.SIGNER_NAME)).not.toBeInTheDocument();
  });

  it('keeps flat list for answers without domain fields', async() => {
    fetchSctInvitation.mockResolvedValue({
      id: 11,
      formType: 'ADULT',
      answers: [
        { formItemId: 1, itemNo: 1, promptText: '나는', answerText: '평온하다' }
      ]
    });
    render(<SctClientQuestionnairePanel client={{ id: 9, name: '테스트' }} />);
    const openBtn = await screen.findByRole('button', { name: '열람' });
    fireEvent.click(openBtn);
    await waitFor(() => {
      expect(screen.getByText('평온하다')).toBeInTheDocument();
    });
    expect(screen.queryByTestId(SCT_TEST_ID.ADMIN_ANSWER_DOMAIN)).not.toBeInTheDocument();
  });
});
