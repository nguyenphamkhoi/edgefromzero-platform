import { seriesSchema, toCreateRequest, toEditRequest } from './schemas';

describe('seriesSchema', () => {
  it('accepts a series without a slug and trims its fields when they are valid', () => {
    const parsed = seriesSchema.parse({ title: '  Risk basics ', slug: '', description: ' About ', status: 'ongoing' });

    expect(parsed).toEqual({ title: 'Risk basics', slug: '', description: 'About', status: 'ongoing' });
    expect(toCreateRequest(parsed)).toEqual({ title: 'Risk basics', description: 'About', status: 'ongoing' });
    expect(toEditRequest(parsed)).toEqual({ title: 'Risk basics', description: 'About', status: 'ongoing' });
  });

  it('keeps a given slug when it follows the slug rule', () => {
    const parsed = seriesSchema.parse({ title: 'T', slug: 'risk-101', description: '', status: 'completed' });

    expect(toCreateRequest(parsed)).toEqual({ title: 'T', slug: 'risk-101', description: '', status: 'completed' });
  });

  it('refuses a blank or symbol-only title, a bad slug and long fields when they break the limits', () => {
    const bad = [
      { title: '   ', slug: '', description: '', status: 'ongoing' },
      { title: '!!!', slug: '', description: '', status: 'ongoing' },
      { title: 'x'.repeat(121), slug: '', description: '', status: 'ongoing' },
      { title: 'T', slug: 'Bad Slug', description: '', status: 'ongoing' },
      { title: 'T', slug: 'a'.repeat(81), description: '', status: 'ongoing' },
      { title: 'T', slug: '', description: 'x'.repeat(501), status: 'ongoing' },
      { title: 'T', slug: '', description: '', status: 'paused' },
    ];
    for (const values of bad) {
      expect(seriesSchema.safeParse(values).success).toBe(false);
    }
  });
});
