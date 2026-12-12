import { render, screen, within } from '@testing-library/react';
import { BarChart, LineChart, linePath } from '.';

describe('linePath', () => {
  it('follows the points left to right when the values are above zero', () => {
    // Range 0…2.5 on a 100 × 50 box: y = (2.5 − v) × 20.
    expect(linePath([1, 0.5, 2.5], { left: 0, top: 0, width: 100, height: 50 })).toBe('M0,30 L50,40 L100,0');
  });

  it('keeps zero inside the range when every value is negative', () => {
    // Range −2…0 on a 10 × 20 box from (5, 5): y = 5 + (0 − v) × 10.
    expect(linePath([-1, -2], { left: 5, top: 5, width: 10, height: 20 })).toBe('M5,15 L15,25');
  });
});

describe('LineChart', () => {
  it('names the chart and lists the points in a table when it renders', () => {
    render(
      <LineChart
        title="Equity curve in R"
        valueLabel="Cumulative R"
        axisLabel="Closed trades"
        points={[
          { label: 'Trade 1', value: 1 },
          { label: 'Trade 2', value: -0.5 },
        ]}
      />,
    );

    expect(screen.getByRole('img', { name: 'Equity curve in R' })).toBeInTheDocument();
    expect(screen.getByTestId('line-path').getAttribute('d')).toMatch(/^M.+ L.+$/);
    const table = screen.getByRole('table', { name: 'Equity curve in R' });
    expect(within(table).getByRole('rowheader', { name: 'Trade 2' })).toBeInTheDocument();
    expect(within(table).getByText('-0.5')).toBeInTheDocument();
  });

  it('draws no line when there are no points', () => {
    render(<LineChart title="Empty" valueLabel="R" axisLabel="Trades" points={[]} />);

    expect(screen.queryByTestId('line-path')).toBeNull();
  });
});

describe('BarChart', () => {
  it('draws one bar per category, red below zero, when it renders', () => {
    render(
      <BarChart
        title="Total R by weekday"
        valueLabel="Total R"
        axisLabel="Weekday"
        bars={[
          { label: 'Mon', value: 2 },
          { label: 'Tue', value: -1 },
          { label: 'Wed', value: 0 },
        ]}
      />,
    );

    const bars = screen.getAllByTestId('bar');
    expect(bars).toHaveLength(3);
    expect(bars[0]).toHaveAttribute('fill', '#52c41a');
    expect(bars[1]).toHaveAttribute('fill', '#ff4d4f');
    expect(bars[2]).toHaveAttribute('height', '0');
    expect(screen.getByRole('img', { name: 'Total R by weekday' })).toBeInTheDocument();
    expect(screen.getByRole('table', { name: 'Total R by weekday' })).toBeInTheDocument();
  });
});
