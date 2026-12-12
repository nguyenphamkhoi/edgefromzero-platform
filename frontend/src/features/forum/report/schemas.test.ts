import { REPORT_TEXT_MAX, reportSchema } from './schemas';

describe('reportSchema', () => {
  it('accepts a reason without text when the reason is not Other', () => {
    expect(reportSchema.safeParse({ reason: 'SPAM', text: '  ' })).toEqual({
      success: true,
      data: { reason: 'SPAM', text: '' },
    });
  });

  it('asks for a text when the reason is Other and the text is blank', () => {
    const result = reportSchema.safeParse({ reason: 'OTHER', text: '   ' });
    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.path).toEqual(['text']);
  });

  it('refuses a text when it is longer than the limit', () => {
    const result = reportSchema.safeParse({ reason: 'ABUSE', text: 'x'.repeat(REPORT_TEXT_MAX + 1) });
    expect(result.success).toBe(false);
  });

  it('asks for a reason when none is chosen', () => {
    const result = reportSchema.safeParse({ reason: undefined, text: '' });
    expect(result.error?.issues[0]?.message).toBe('Choose a reason.');
  });
});
