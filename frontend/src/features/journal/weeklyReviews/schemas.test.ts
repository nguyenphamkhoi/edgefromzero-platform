import { ISO_WEEK, notesSchema, pastWeekSchema, toUpdateRequest } from './schemas';

describe('weekly review schemas', () => {
  it('accepts ISO weeks 01 to 53 only when the text is a week', () => {
    expect(ISO_WEEK.test('2026-W50')).toBe(true);
    expect(ISO_WEEK.test('2026-W53')).toBe(true);
    expect(ISO_WEEK.test('2026-W54')).toBe(false);
    expect(ISO_WEEK.test('2026-W00')).toBe(false);
    expect(ISO_WEEK.test('2026-50')).toBe(false);
    expect(pastWeekSchema.safeParse({ isoWeek: ' 2026-W01 ' }).success).toBe(true);
    expect(pastWeekSchema.safeParse({ isoWeek: '' }).success).toBe(false);
  });

  it('refuses a text longer than 4 000 characters after trimming when the notes are checked', () => {
    expect(notesSchema.safeParse({ notes: `  ${'x'.repeat(4000)}  `, focusNextWeek: '' }).success).toBe(true);
    expect(notesSchema.safeParse({ notes: 'x'.repeat(4001), focusNextWeek: '' }).success).toBe(false);
  });

  it('sends blank texts as null with the completion and version when the request is built', () => {
    expect(toUpdateRequest({ notes: 'Calm', focusNextWeek: '' }, true, 3)).toEqual({
      notes: 'Calm',
      focusNextWeek: null,
      completed: true,
      version: 3,
    });
  });
});
