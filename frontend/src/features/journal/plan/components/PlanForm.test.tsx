import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { Checklist } from '../../checklist/types';
import type { Setup } from '../../setups/types';
import type { Trade } from '../../trades/types';
import type { TradePlan } from '../types';
import { PlanForm } from './PlanForm';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

const trade = {
  id: 't1',
  setupId: 's1',
  setupName: 'Breakout',
  status: 'PLANNED',
  version: 1,
} as Trade;

const setup = (id: string, name: string, confluences: string[]): Setup => ({
  id,
  name,
  description: null,
  timeframes: ['H1'],
  rules: [],
  confluences,
  active: true,
  version: 0,
});

const breakout = setup('s1', 'Breakout', ['London open', 'Fib 61.8']);
const scalp = setup('s2', 'Scalp', ['VWAP reclaim']);

const emptyPlan: TradePlan = {
  setupId: 's1',
  thesis: null,
  confluences: [],
  htfContext: null,
  rationale: null,
  invalidation: null,
  confidence: null,
  emotionsBefore: [],
  emotionBeforeIntensity: null,
  checklist: [],
  complete: false,
};

const avoidStop = { itemKey: 'avoid:m1', text: 'Avoid: Moved the stop', source: 'AVOID_MISTAKE' } as const;

const checklists: Record<string, Checklist> = {
  s1: {
    items: [
      { itemKey: 'rule:s1:1', text: 'Trend on H4', source: 'SETUP_RULE' },
      { itemKey: 'rule:s1:2', text: 'Volume rises', source: 'SETUP_RULE' },
      avoidStop,
    ],
  },
  s2: { items: [{ itemKey: 'rule:s2:1', text: 'Above the VWAP', source: 'SETUP_RULE' }, avoidStop] },
  '': { items: [avoidStop] },
};

function renderForm(plan: TradePlan = emptyPlan) {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string, config?: { params?: unknown }) => {
    if (url === '/api/v1/journal/trades/t1/plan') return Promise.resolve({ data: plan });
    if (url === '/api/v1/journal/checklist') {
      const setupId = (config?.params as { setupId?: string } | undefined)?.setupId ?? '';
      return Promise.resolve({ data: checklists[setupId] });
    }
    if (url === '/api/v1/journal/setups')
      return Promise.resolve({ data: { items: [breakout, scalp], page: 0, size: 100, total: 2 } });
    if (url === '/api/v1/journal/setups/s1') return Promise.resolve({ data: breakout });
    if (url === '/api/v1/journal/setups/s2') return Promise.resolve({ data: scalp });
    return Promise.reject(new Error(`Unexpected GET ${url}`));
  });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <PlanForm trade={trade} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

async function openSelect(name: string) {
  fireEvent.mouseDown(await screen.findByRole('combobox', { name }));
}

async function choose(selectName: string, optionLabel: string) {
  await openSelect(selectName);
  const option = (await screen.findAllByTitle(optionLabel)).at(-1);
  if (!option) throw new Error(`No option ${optionLabel}`);
  fireEvent.click(option);
}

beforeEach(() => useAuthStore.setState({ user: member }));

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('PlanForm', () => {
  it('offers the confluences of the chosen setup when the setup changes', async () => {
    renderForm();

    await openSelect('Confluences');
    expect((await screen.findAllByTitle('London open')).length).toBeGreaterThan(0);

    await choose('Setup', 'Scalp');
    await openSelect('Confluences');

    expect((await screen.findAllByTitle('VWAP reclaim')).length).toBeGreaterThan(0);
    await waitFor(() => expect(screen.queryByTitle('London open')).toBeNull());
  });

  it('asks for the intensity and sends nothing when an emotion is chosen without one', async () => {
    const put = vi.spyOn(apiClient, 'put');
    const user = userEvent.setup();
    renderForm();

    await user.click(await screen.findByRole('button', { name: 'Anxious' }));
    await user.click(screen.getByRole('button', { name: 'Save plan' }));

    expect(await screen.findByText('Choose how strong the feeling was, from 1 to 5.')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });

  it('saves the whole plan with the setup when the form is valid', async () => {
    const saved: TradePlan = {
      ...emptyPlan,
      thesis: 'Range break',
      invalidation: 'Back inside the range',
      confidence: 4,
      emotionsBefore: ['CALM'],
      emotionBeforeIntensity: 2,
      complete: true,
    };
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: saved });
    const user = userEvent.setup();
    renderForm();

    await user.type(await screen.findByLabelText('Thesis'), 'Range break');
    await user.type(screen.getByLabelText('Invalidation'), 'Back inside the range');
    await user.click(within(screen.getByRole('radiogroup', { name: 'Confidence' })).getByText('4'));
    await user.click(screen.getByRole('button', { name: 'Calm' }));
    await user.click(within(screen.getByRole('radiogroup', { name: 'Intensity' })).getByText('2'));
    await user.click(screen.getByRole('button', { name: 'Save plan' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/journal/trades/t1/plan', {
        setupId: 's1',
        thesis: 'Range break',
        confluences: [],
        htfContext: null,
        rationale: null,
        invalidation: 'Back inside the range',
        confidence: 4,
        emotionsBefore: ['CALM'],
        emotionBeforeIntensity: 2,
        checklist: [],
      }),
    );
    expect(await screen.findByText('Plan saved.')).toBeInTheDocument();
    expect(screen.getByText('Complete plan')).toBeInTheDocument();
  });
  it('shows the checklist items of the chosen setup when the setup changes', async () => {
    renderForm();

    expect(await screen.findByRole('radiogroup', { name: 'Trend on H4' })).toBeInTheDocument();
    expect(screen.getByRole('radiogroup', { name: 'Avoid: Moved the stop' })).toBeInTheDocument();

    await choose('Setup', 'Scalp');

    expect(await screen.findByRole('radiogroup', { name: 'Above the VWAP' })).toBeInTheDocument();
    expect(screen.queryByRole('radiogroup', { name: 'Trend on H4' })).toBeNull();
  });

  it('sends the answers with the plan and keeps the avoid answers when the setup changes', async () => {
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: emptyPlan });
    const user = userEvent.setup();
    renderForm();

    await user.click(within(await screen.findByRole('radiogroup', { name: 'Trend on H4' })).getByText('Yes'));
    await user.click(within(screen.getByRole('radiogroup', { name: 'Avoid: Moved the stop' })).getByText('No'));
    await user.click(screen.getByRole('button', { name: 'Save plan' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith(
        '/api/v1/journal/trades/t1/plan',
        expect.objectContaining({
          setupId: 's1',
          checklist: [
            { itemKey: 'rule:s1:1', itemText: 'Trend on H4', answer: 'YES' },
            { itemKey: 'avoid:m1', itemText: 'Avoid: Moved the stop', answer: 'NO' },
          ],
        }),
      ),
    );
    expect(await screen.findByText('Plan saved.')).toBeInTheDocument();

    await choose('Setup', 'Scalp');
    await screen.findByRole('radiogroup', { name: 'Above the VWAP' });
    await user.click(within(screen.getByRole('radiogroup', { name: 'Above the VWAP' })).getByText('N/A'));
    // The leaving loading icon of the first save stays in the button's name under jsdom.
    await user.click(screen.getByRole('button', { name: /Save plan/ }));

    await waitFor(() =>
      expect(put).toHaveBeenLastCalledWith(
        '/api/v1/journal/trades/t1/plan',
        expect.objectContaining({
          setupId: 's2',
          checklist: [
            { itemKey: 'rule:s2:1', itemText: 'Above the VWAP', answer: 'NA' },
            { itemKey: 'avoid:m1', itemText: 'Avoid: Moved the stop', answer: 'NO' },
          ],
        }),
      ),
    );
  });

  it('renders the stored answers with their texts when the setup changed since', async () => {
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: emptyPlan });
    const user = userEvent.setup();
    renderForm({
      ...emptyPlan,
      checklist: [
        { itemKey: 'rule:s1:1', itemText: 'Trend on H1', answer: 'YES' },
        { itemKey: 'rule:s1:3', itemText: 'News checked', answer: 'NA' },
        { itemKey: 'avoid:m7', itemText: 'Avoid: Revenge trade', answer: 'NO' },
      ],
    });

    const trend = await screen.findByRole('radiogroup', { name: 'Trend on H4' });
    expect(within(trend).getByRole('radio', { name: 'Yes' })).toBeChecked();
    expect(screen.getByText('Answered as: Trend on H1')).toBeInTheDocument();
    expect(screen.getByText('Earlier answers')).toBeInTheDocument();
    expect(screen.getByText('News checked')).toBeInTheDocument();
    expect(screen.getByText('Avoid: Revenge trade')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Save plan' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith(
        '/api/v1/journal/trades/t1/plan',
        expect.objectContaining({
          checklist: [
            { itemKey: 'rule:s1:1', itemText: 'Trend on H1', answer: 'YES' },
            { itemKey: 'rule:s1:3', itemText: 'News checked', answer: 'NA' },
            { itemKey: 'avoid:m7', itemText: 'Avoid: Revenge trade', answer: 'NO' },
          ],
        }),
      ),
    );
  });
});
