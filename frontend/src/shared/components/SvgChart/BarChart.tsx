import { useId } from 'react';
import { ChartTable } from './ChartTable';
import { type PlotBox, valueRange, yOf } from './scale';

/** One bar: its label under the axis and its value (negative bars hang below the zero line). */
export interface Bar {
  label: string;
  value: number;
}

interface BarChartProps {
  /** The chart's accessible name, also the caption of its data table. */
  title: string;
  bars: readonly Bar[];
  /** The name of the value axis, such as `Total R`. */
  valueLabel: string;
  /** The name of the category axis, such as `Weekday`. */
  axisLabel: string;
  width?: number;
  height?: number;
}

const PAD = { left: 56, right: 16, top: 16, bottom: 48 };
const POSITIVE = '#52c41a';
const NEGATIVE = '#ff4d4f';

/**
 * A bar chart in plain SVG (decision 24): one bar per category from the zero line, green above and red below, the
 * lowest and highest value on the value axis, axis names, an accessible `<title>` and the data as a table for screen
 * readers.
 */
export function BarChart({ title, bars, valueLabel, axisLabel, width = 640, height = 220 }: BarChartProps) {
  const titleId = useId();
  const box: PlotBox = {
    left: PAD.left,
    top: PAD.top,
    width: width - PAD.left - PAD.right,
    height: height - PAD.top - PAD.bottom,
  };
  const range = valueRange(bars.map((bar) => bar.value));
  const zero = yOf(0, range, box);
  const slot = bars.length > 0 ? box.width / bars.length : box.width;
  const barWidth = Math.max(slot * 0.7, 1);

  return (
    <figure style={{ margin: 0, position: 'relative' }}>
      <svg
        role="img"
        aria-labelledby={titleId}
        viewBox={`0 0 ${width} ${height}`}
        width="100%"
        style={{ maxWidth: width, display: 'block' }}
      >
        <title id={titleId}>{title}</title>
        <line x1={box.left} x2={box.left} y1={box.top} y2={box.top + box.height} stroke="#bfbfbf" />
        <line x1={box.left} x2={box.left + box.width} y1={zero} y2={zero} stroke="#bfbfbf" />
        <text x={box.left - 6} y={box.top + 4} textAnchor="end" fontSize={11}>
          {range.max}
        </text>
        {range.min < 0 && (
          <text x={box.left - 6} y={box.top + box.height + 4} textAnchor="end" fontSize={11}>
            {range.min}
          </text>
        )}
        {bars.map((bar, index) => {
          const y = yOf(bar.value, range, box);
          const x = box.left + index * slot + (slot - barWidth) / 2;
          return (
            <g key={index}>
              <rect
                data-testid="bar"
                x={x}
                y={Math.min(y, zero)}
                width={barWidth}
                height={Math.abs(zero - y)}
                fill={bar.value < 0 ? NEGATIVE : POSITIVE}
              >
                <title>{`${bar.label}: ${bar.value}`}</title>
              </rect>
              <text x={x + barWidth / 2} y={box.top + box.height + 14} textAnchor="middle" fontSize={10}>
                {bar.label}
              </text>
            </g>
          );
        })}
        <text x={box.left + box.width / 2} y={height - 6} textAnchor="middle" fontSize={12}>
          {axisLabel}
        </text>
        <text
          x={12}
          y={box.top + box.height / 2}
          textAnchor="middle"
          fontSize={12}
          transform={`rotate(-90 12 ${box.top + box.height / 2})`}
        >
          {valueLabel}
        </text>
      </svg>
      <ChartTable
        caption={title}
        labelHeader={axisLabel}
        valueHeader={valueLabel}
        rows={bars.map((bar) => ({ label: bar.label, value: String(bar.value) }))}
      />
    </figure>
  );
}
