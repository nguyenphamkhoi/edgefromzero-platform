import { approveAtSchema, EMPTY_POST, postSchema, sendBackSchema, toRequest, type PostFormValues } from './schemas';

const valid: PostFormValues = {
  ...EMPTY_POST,
  title: 'Backtesting a breakout',
  excerpt: 'How to test a breakout rule on ten years of gold prices without fooling yourself.',
  topics: ['Backtesting'],
  bodyHtml: '<p>Body</p>',
};

function messages(values: PostFormValues): Record<string, string> {
  const result = postSchema.safeParse(values);
  if (result.success) return {};
  return Object.fromEntries(result.error.issues.map((issue) => [issue.path.join('.'), issue.message]));
}

describe('postSchema', () => {
  it('accepts the post when every field is within the limits', () => {
    expect(messages(valid)).toEqual({});
  });

  it('refuses the post when the title, excerpt and topics break the limits', () => {
    expect(messages({ ...valid, title: '   ', excerpt: 'Too short.', topics: ['a', 'b', 'c', 'd', 'e', 'f'] })).toEqual(
      {
        title: 'Enter a title.',
        excerpt: 'Use at least 50 characters.',
        topics: 'Use at most 5 topics.',
      },
    );
    expect(messages({ ...valid, title: 'x'.repeat(71), excerpt: 'x'.repeat(161), topics: [] })).toEqual({
      title: 'Use at most 70 characters.',
      excerpt: 'Use at most 160 characters.',
      topics: 'Add at least one topic.',
    });
  });

  it('refuses a topic when it is too long or has no letter or digit', () => {
    expect(messages({ ...valid, topics: ['x'.repeat(51), '???'] })).toEqual({
      'topics.0': 'A topic can have at most 50 characters.',
      'topics.1': 'A topic needs at least one letter or digit.',
    });
  });

  it('asks for the error text when the kind is gotcha', () => {
    expect(messages({ ...valid, kind: 'gotcha' })).toEqual({ errorText: 'A gotcha needs the error text.' });
    expect(messages({ ...valid, kind: 'gotcha', errorText: 'x'.repeat(201) })).toEqual({
      errorText: 'Use at most 200 characters.',
    });
  });

  it('asks for alt text when a cover is set', () => {
    expect(messages({ ...valid, coverKey: 'public/content/a.png' })).toEqual({ coverAlt: 'Describe the cover image.' });
  });

  it('takes the id from a YouTube link and refuses anything else', () => {
    const parsed = postSchema.parse({ ...valid, youtubeId: 'https://youtu.be/dQw4w9WgXcQ' });
    expect(parsed.youtubeId).toBe('dQw4w9WgXcQ');
    expect(messages({ ...valid, youtubeId: 'not a video' })).toEqual({
      youtubeId: 'Enter a YouTube link or its 11-character video id.',
    });
  });

  it('refuses a repository tag when it has other characters or is too long', () => {
    expect(messages({ ...valid, repoRef: 'v1.2 beta' })).toEqual({ repoRef: 'Use letters, digits and . _ / - only.' });
    expect(messages({ ...valid, repoRef: 'v'.repeat(101) })).toEqual({ repoRef: 'Use at most 100 characters.' });
    expect(messages({ ...valid, repoRef: 'release/v1.2_rc-1' })).toEqual({});
  });

  it('refuses a body when it is over 300 000 characters', () => {
    expect(messages({ ...valid, bodyHtml: 'x'.repeat(300_001) })).toEqual({
      bodyHtml: 'The body is too long. Split the post or shorten it.',
    });
  });
});

describe('toRequest', () => {
  it('sends null for blank optional fields and drops the error text when the kind is not gotcha', () => {
    const request = toRequest(postSchema.parse({ ...valid, errorText: 'left over', coverAlt: 'orphan' }));

    expect(request).toEqual({
      title: valid.title,
      excerpt: valid.excerpt,
      kind: 'article',
      errorText: null,
      bodyHtml: '<p>Body</p>',
      topics: ['Backtesting'],
      coverKey: null,
      coverAlt: null,
      youtubeId: null,
      repoRef: null,
    });
  });

  it('keeps the error text when the kind is gotcha', () => {
    const request = toRequest(postSchema.parse({ ...valid, kind: 'gotcha', errorText: ' ECONNRESET ' }));

    expect(request.errorText).toBe('ECONNRESET');
  });
});

describe('sendBackSchema', () => {
  it('accepts a comment of 1 to 1000 characters and refuses a blank or longer one', () => {
    expect(sendBackSchema.safeParse({ comment: 'Fix the intro.' }).success).toBe(true);
    expect(sendBackSchema.safeParse({ comment: '   ' }).success).toBe(false);
    expect(sendBackSchema.safeParse({ comment: 'x'.repeat(1001) }).success).toBe(false);
  });
});

describe('approveAtSchema', () => {
  it('accepts a future time and refuses none or a past one', () => {
    expect(approveAtSchema.safeParse({ publishAt: new Date(Date.now() + 60_000) }).success).toBe(true);
    const none = approveAtSchema.safeParse({ publishAt: null });
    expect(none.error?.issues[0]?.message).toBe('Choose when the post goes live.');
    const past = approveAtSchema.safeParse({ publishAt: new Date(Date.now() - 60_000) });
    expect(past.error?.issues[0]?.message).toBe('The time must be in the future.');
  });
});
