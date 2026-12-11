import { buildToc, parseTimestamp, timestampUrl } from './headings';

describe('parseTimestamp', () => {
  it('reads minutes and seconds when the heading ends with [t=m:ss]', () => {
    expect(parseTimestamp('Position sizing [t=4:05]')).toEqual({
      text: 'Position sizing',
      seconds: 245,
      label: '4:05',
    });
  });

  it('reads hours when the marker is [t=h:mm:ss]', () => {
    expect(parseTimestamp('Wrap-up [t=1:02:03] ')).toEqual({ text: 'Wrap-up', seconds: 3723, label: '1:02:03' });
  });

  it('gives no position when the heading has no marker or the marker is not at its end', () => {
    expect(parseTimestamp('  Plain heading ')).toEqual({ text: 'Plain heading', seconds: null, label: null });
    expect(parseTimestamp('[t=1:00] first')).toEqual({ text: '[t=1:00] first', seconds: null, label: null });
  });

  it('removes the marker without a position when seconds or minutes are out of range', () => {
    expect(parseTimestamp('Bad [t=1:75]')).toEqual({ text: 'Bad', seconds: null, label: null });
    expect(parseTimestamp('Bad [t=1:60:00]')).toEqual({ text: 'Bad', seconds: null, label: null });
  });

  it('builds the video link at that second when given an id', () => {
    expect(timestampUrl('dQw4w9WgXcQ', 245)).toBe('https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=245s');
  });
});

describe('buildToc', () => {
  it('lists h2 and h3 in order with unique ids when headings repeat', () => {
    const toc = buildToc(
      '<h2>Setup</h2><p>x</p><h3>Data [t=0:30]</h3><h4>Skipped</h4><h2>Setup</h2><h2>Setup 2</h2><h3>Setup</h3>',
    );

    expect(toc.map((e) => [e.level, e.id, e.text])).toEqual([
      [2, 'setup', 'Setup'],
      [3, 'data', 'Data'],
      [2, 'setup-2', 'Setup'],
      [2, 'setup-2-2', 'Setup 2'],
      [3, 'setup-3', 'Setup'],
    ]);
    expect(toc[1]?.seconds).toBe(30);
  });

  it('gives a heading without letters or digits a fallback id when its slug is empty', () => {
    expect(buildToc('<h2>!!!</h2>')[0]?.id).toBe('section');
  });

  it('leaves out headings inside code blocks when the renderer would not show them as headings', () => {
    expect(buildToc('<pre><code><h2>not a heading</h2></code></pre><h2>Real</h2>').map((e) => e.id)).toEqual(['real']);
  });
});
