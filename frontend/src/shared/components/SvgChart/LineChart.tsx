import { useId } from 'react';
import { ChartTable } from './ChartTable';
import { coordinate, type PlotBox, valueRange, xOf, yOf } from './scale';

/** One point of a line: its value and the label the data table and the tooltip show. */
export interface LinePoint {
  label: string;
  value: number;
}

interface LineChartProps {
  /** The chart's accessible name, also the caption of its data table. */
  title: string;
  points: readonly LinePoint[];
  /** The name of the value axis, such as `Cumulative R`. */
  valueLabel: string;
  /** The name of the horizontal axis, such as `Closed trades`. */
  axisLabel: string;
  width?: number;
  height?: number;
}

const PAD = { left: 56, right: 16, top: 16, bottom: 36 };

/** The SVG path through the points, left to right in their order, in `box`. */
export function linePath(values: readonly number[], box: PlotBox): string {
  const range = valueRange(values);
  return values
    .map(
      (value, index) =>
        `${index === 0 ? 'M' : 'L'}${coordinate(xOf(index, values.length, box))},${coordinate(yOf(value, range, box))}`,
    )
    .join(' ');
}

/**
 * A line chart in plain SVG (decision 24): the values in their order, the zero line, the lowest and highest value on the
 * value axis, axis names, an accessible `<title>` and the data as a table for screen readers.
 */
export function LineChart({ title, points, valueLabel, axisLabel, width = 640, height = 240 }: LineChartProps) {
  const titleId = useId();
  const box: PlotBox = {
    left: PAD.left,
    top: PAD.top,
    width: width - PAD.left - PAD.right,
    height: height - PAD.top - PAD.bottom,
  };
  const values = points.map((point) => point.value);
  const range = valueRange(values);
  const zero = yOf(0, range, box);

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
        <line x1={box.left} x2={box.left + box.width} y1={zero} y2={zero} stroke="#bfbfbf" strokeDasharray="4 3" />
        <text x={box.left - 6} y={box.top + 4} textAnchor="end" fontSize={11}>
          {range.max}
        </text>
        <text x={box.left - 6} y={zero + 4} textAnchor="end" fontSize={11}>
          0
        </text>
        {range.min < 0 && (
          <text x={box.left - 6} y={box.top + box.height + 4} textAnchor="end" fontSize={11}>
            {range.min}
          </text>
        )}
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
        {points.length > 0 && (
          <path data-testid="line-path" d={linePath(values, box)} fill="none" stroke="#1677ff" strokeWidth={2} />
        )}
      </svg>
      <ChartTable
        caption={title}
        labelHeader={axisLabel}
        valueHeader={valueLabel}
        rows={points.map((point) => ({ label: point.label, value: String(point.value) }))}
      />
    </figure>
  );
}
