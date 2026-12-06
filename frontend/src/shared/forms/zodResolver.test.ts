import { describe, expect, it } from 'vitest';
import { z } from 'zod';
import { zodResolver } from './zodResolver';

const schema = z.object({
  email: z.string().trim().toLowerCase().min(1, 'Enter your email address.'),
  age: z.number().min(18, 'Too young.'),
  address: z.object({ city: z.string().min(1, 'Enter a city.') }),
});

const options = { criteriaMode: 'firstError' as const, fields: {}, shouldUseNativeValidation: false };

describe('zodResolver', () => {
  it('returns the parsed values and no errors when the input is valid', async () => {
    const result = await zodResolver(schema)(
      { email: '  A@B.C ', age: 20, address: { city: 'Hue' } },
      undefined,
      options,
    );

    expect(result.errors).toEqual({});
    expect(result.values).toEqual({ email: 'a@b.c', age: 20, address: { city: 'Hue' } });
  });

  it('returns one error per field and no values when the input is invalid', async () => {
    const result = await zodResolver(schema)({ email: ' ', age: 3, address: { city: '' } }, undefined, options);

    expect(result.values).toEqual({});
    expect(result.errors.email?.message).toBe('Enter your email address.');
    expect(result.errors.age?.message).toBe('Too young.');
    expect(result.errors.address?.city?.message).toBe('Enter a city.');
  });

  it('keeps the first message when a field has several issues', async () => {
    const two = z.object({
      name: z
        .string()
        .min(3, 'Short.')
        .regex(/^[a-z]+$/, 'Letters only.'),
    });

    const result = await zodResolver(two)({ name: '1' }, undefined, options);

    expect(result.errors.name?.message).toBe('Short.');
  });
});
