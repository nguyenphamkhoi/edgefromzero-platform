import {
  changedValues,
  describeDefault,
  fieldMessage,
  isHttpsAddress,
  SETTINGS,
  settingsSchema,
  toFormValues,
  type SettingsFormData,
  type SettingsFormValues,
} from './schemas';
import { testSettings } from './testSettings';

function parse(change: (values: SettingsFormValues) => void) {
  const values = toFormValues(testSettings());
  change(values);
  return settingsSchema.safeParse(values);
}

function messagesAt(result: ReturnType<typeof parse>, path: string): string[] {
  return result.success ? [] : result.error.issues.filter((i) => i.path.join('.') === path).map((i) => i.message);
}

describe('settings schemas', () => {
  it('lists every key of the API once when the page builds its fields', () => {
    expect(SETTINGS.map((s) => s.key)).toEqual(testSettings().map((s) => s.key));
  });

  it('maps a no-limit "" to an empty input and back when the form loads and saves', () => {
    const values = toFormValues(testSettings());
    expect(values.forum.limits.level3.threadsPerDay).toBeNull();
    expect(values.forum.limits.level0.threadsPerDay).toBe(3);

    values.forum.limits.level2.threadsPerDay = null;
    values.forum.limits.level1.threadsPerDay = null;
    values.forum.limits.level0.threadsPerDay = null;
    const data = settingsSchema.parse(values);

    expect(changedValues(data, testSettings())).toEqual({
      'forum.limits.level0.threadsPerDay': '',
      'forum.limits.level1.threadsPerDay': '',
      'forum.limits.level2.threadsPerDay': '',
    });
  });

  it('gives no change when the values equal the effective ones after trimming', () => {
    const settings = testSettings({ 'site.socialLinks': [{ name: 'YouTube', url: 'https://example.com/channel' }] });
    const values = toFormValues(settings);
    values.site.name = '  EdgeFromZero  ';

    expect(changedValues(settingsSchema.parse(values), settings)).toEqual({});
  });

  it('gives only the changed keys when some values differ', () => {
    const values = toFormValues(testSettings());
    values.site.name = 'Edge';
    values.registration.open = false;
    values.site.socialLinks = [{ name: 'Blog', url: 'https://example.com' }];
    values.quota.forumImageMb = 60;

    expect(changedValues(settingsSchema.parse(values) as SettingsFormData, testSettings())).toEqual({
      'site.name': 'Edge',
      'registration.open': false,
      'site.socialLinks': [{ name: 'Blog', url: 'https://example.com' }],
      'quota.forumImageMb': 60,
    });
  });

  it('refuses texts beyond their limits and on more than one line', () => {
    const result = parse((v) => {
      v.site.name = ' ';
      v.site.tagline = 'x'.repeat(121);
      v.site.description = 'x'.repeat(301);
      v.site.banner = 'one\ntwo';
    });

    expect(messagesAt(result, 'site.name')).toEqual(['Enter a value.']);
    expect(messagesAt(result, 'site.tagline')).toEqual(['Use at most 120 characters.']);
    expect(messagesAt(result, 'site.description')).toEqual(['Use at most 300 characters.']);
    expect(messagesAt(result, 'site.banner')).toEqual(['Use one line without control characters.']);
  });

  it('refuses empty, fractional and out-of-range numbers', () => {
    const result = parse((v) => {
      v.trust.level1.readMinutes = null;
      v.trust.level1.replies = 2.5;
      v.trust.level1.accountDays = 3651;
      v.quota.contentImageMb = 0;
      v.forum.limits.imageMinLevel = 4;
      v.forum.limits.level0.linksPerPost = 101;
    });

    expect(messagesAt(result, 'trust.level1.readMinutes')).toEqual(['Enter a whole number from 0 to 100,000.']);
    expect(messagesAt(result, 'trust.level1.replies')).toEqual(['Enter a whole number from 0 to 100,000.']);
    expect(messagesAt(result, 'trust.level1.accountDays')).toEqual(['Enter a whole number from 0 to 3,650.']);
    expect(messagesAt(result, 'quota.contentImageMb')).toEqual(['Enter a whole number from 1 to 10,000.']);
    expect(messagesAt(result, 'forum.limits.imageMinLevel')).toEqual(['Enter a whole number from 0 to 3.']);
    expect(messagesAt(result, 'forum.limits.level0.linksPerPost')).toEqual([
      'Enter a whole number from 0 to 100, or leave it empty for no limit.',
    ]);
  });

  it('refuses level 2 thresholds below level 1 when both are valid', () => {
    const result = parse((v) => {
      v.trust.level2.replies = 4;
      v.trust.level2.accountDays = 1;
    });

    expect(messagesAt(result, 'trust.level2.replies')).toEqual(['Must not be below level 1 (5).']);
    expect(messagesAt(result, 'trust.level2.accountDays')).toEqual(['Must not be below level 1 (2).']);
  });

  it('refuses a forum limit below the level under it, and a limit above a level with none', () => {
    const result = parse((v) => {
      v.forum.limits.level1.repliesPerDay = 10;
      v.forum.limits.level3.linksPerPost = 50;
    });

    expect(messagesAt(result, 'forum.limits.level1.repliesPerDay')).toEqual(['Must not be below level 0 (20).']);
    expect(messagesAt(result, 'forum.limits.level3.linksPerPost')).toEqual([
      'Level 2 has no limit, so leave this one empty too.',
    ]);
  });

  it('accepts the defaults', () => {
    expect(parse(() => {}).success).toBe(true);
  });

  it('refuses more than 8 social links and links that are not named https addresses', () => {
    const many = parse((v) => {
      v.site.socialLinks = Array.from({ length: 9 }, (_, i) => ({ name: `L${i}`, url: 'https://example.com' }));
    });
    const bad = parse((v) => {
      v.site.socialLinks = [{ name: '', url: 'http://example.com' }];
    });

    expect(messagesAt(many, 'site.socialLinks')).toEqual(['Add at most 8 links.']);
    expect(messagesAt(bad, 'site.socialLinks.0.name')).toEqual(['Enter a name.']);
    expect(messagesAt(bad, 'site.socialLinks.0.url')).toEqual([
      'Enter an https address, such as https://example.com/channel.',
    ]);
  });

  it('accepts only absolute https addresses with a host and no user info', () => {
    expect(isHttpsAddress('https://example.com/a')).toBe(true);
    expect(isHttpsAddress('http://example.com')).toBe(false);
    expect(isHttpsAddress('https://user:pw@example.com')).toBe(false);
    expect(isHttpsAddress('https://exa mple.com')).toBe(false);
    expect(isHttpsAddress('example.com')).toBe(false);
  });

  it('describes defaults in words', () => {
    expect(describeDefault('limit', '')).toBe('no limit');
    expect(describeDefault('count', 10000)).toBe('10,000');
    expect(describeDefault('flag', true)).toBe('on');
    expect(describeDefault('text', '')).toBe('empty');
    expect(describeDefault('links', [])).toBe('no links');
  });

  it('drops the key from the server message when it starts with it', () => {
    expect(fieldMessage('site.name', 'site.name must be 1 to 60 characters.')).toBe('Must be 1 to 60 characters.');
    expect(fieldMessage('site.name', 'Something else.')).toBe('Something else.');
  });
});
