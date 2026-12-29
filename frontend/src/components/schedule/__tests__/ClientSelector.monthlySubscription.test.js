/**
 * ClientSelector — 월 정액은 기간마다 잔여가 다르므로 매칭 확인에 상담일을 함께 보낸다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';

jest.mock('../../../utils/ajax', () => ({ __esModule: true, apiGet: jest.fn() }));

jest.mock('../../../utils/csrfTokenManager', () => ({ __esModule: true, default: { post: jest.fn() } }));

jest.mock('../../../utils/notification', () => ({
  __esModule: true,
  default: { success: jest.fn(), error: jest.fn(), warning: jest.fn(), info: jest.fn() }
}));

jest.mock('../../ui/Card/ClientCard', () => ({
  __esModule: true,
  default: ({ client, onClick }) => <button type="button" onClick={() => onClick(client)}>{client.name}</button>
}));

import ClientSelector from '../ClientSelector';
import csrfTokenManager from '../../../utils/csrfTokenManager';

const selectClient = async(props) => {
  const onClientSelect = jest.fn();
  render(
    <ClientSelector
      clients={[{ id: 22, name: '내담자A' }]}
      selectedConsultant={{ id: 11 }}
      onClientSelect={onClientSelect}
      {...props}
    />
  );
  fireEvent.click(await screen.findByRole('button', { name: '내담자A' }));
  await waitFor(() => expect(onClientSelect).toHaveBeenCalled());
  return csrfTokenManager.post.mock.calls[0];
};

describe('ClientSelector 매칭 확인', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    global.fetch = jest.fn().mockResolvedValue({ ok: true, json: async() => ({ data: { mappings: [] } }) });
    csrfTokenManager.post.mockResolvedValue({
      ok: true,
      json: async() => ({ success: true, data: { hasMapping: true, remainingSessions: 3 } })
    });
  });

  test('상담일이 있으면 로컬 날짜로 함께 보낸다', async() => {
    const [url, body] = await selectClient({ selectedDate: new Date(2027, 3, 5) });

    expect(url).toBe('/api/v1/schedules/client/mapping/check');
    expect(body).toEqual({ clientId: 22, consultantId: 11, date: '2027-04-05' });
  });

  test('상담일이 없으면 기존 요청 그대로다', async() => {
    const [, body] = await selectClient();

    expect(body).toEqual({ clientId: 22, consultantId: 11 });
  });
});
