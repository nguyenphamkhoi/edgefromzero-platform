import { parseYouTubeId } from './youtube';

describe('parseYouTubeId', () => {
  it.each([
    ['dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42', 'dQw4w9WgXcQ'],
    ['https://youtu.be/dQw4w9WgXcQ?si=abc', 'dQw4w9WgXcQ'],
    ['https://m.youtube.com/watch?v=a_b-c1234XY', 'a_b-c1234XY'],
    ['https://www.youtube.com/embed/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://www.youtube.com/shorts/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['  https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ  ', 'dQw4w9WgXcQ'],
  ])('finds the id when the input is %s', (input, id) => {
    expect(parseYouTubeId(input)).toBe(id);
  });

  it.each([
    'dQw4w9WgXc',
    'dQw4w9WgXcQQ',
    'https://www.youtube.com/watch?v=short',
    'https://evil.example/watch?v=dQw4w9WgXcQ',
    'javascript:alert(1)//dQw4w9WgXcQ',
    'https://www.youtube.com/channel/dQw4w9WgXcQ',
    '',
  ])('gives nothing when the input is %s', (input) => {
    expect(parseYouTubeId(input)).toBeUndefined();
  });
});
