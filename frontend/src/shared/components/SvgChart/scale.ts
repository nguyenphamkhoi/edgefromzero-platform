/** The plot area inside an SVG chart, in SVG units. */
export interface PlotBox {
  left: number;
  top: number;
  width: number;
  height: number;
}

/** The value range a chart shows: always includes 0, never empty. */
export function valueRange(values: readonly number[]): { min: number; max: number } {
  const min = Math.min(0, ...values);
  const max = Math.max(0, ...values);
  return max === min ? { min, max: min + 1 } : { min, max };
}

/** The SVG y of `value` in `box` for the range. */
export function yOf(value: number, range: { min: number; max: number }, box: PlotBox): number {
  return box.top + ((range.max - value) * box.height) / (range.max - range.min);
}

/** The SVG x of the point at `index` of `count`, spread from the left to the right edge (one point in the middle). */
export function xOf(index: number, count: number, box: PlotBox): number {
  return count <= 1 ? box.left + box.width / 2 : box.left + (index * box.width) / (count - 1);
}

/** A coordinate with at most two decimals, for a short and stable path. */
export function coordinate(value: number): string {
  return String(Math.round(value * 100) / 100);
}
