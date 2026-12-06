import type { FieldErrors, FieldValues, Resolver } from 'react-hook-form';
import type { z } from 'zod';

type Errors = Record<string, unknown>;

/** Stores `message` at the dotted `path` of `errors` (`a.0.b` becomes `errors.a[0].b`), keeping the first message. */
function setError(errors: Errors, path: readonly PropertyKey[], message: string, type: string): void {
  let node = errors;
  path.forEach((key, index) => {
    const name = String(key);
    if (index === path.length - 1) {
      if (!(name in node)) node[name] = { type, message };
      return;
    }
    const next = node[name];
    if (typeof next === 'object' && next !== null) {
      node = next as Errors;
    } else {
      const created: Errors = {};
      node[name] = created;
      node = created;
    }
  });
}

/**
 * A small react-hook-form resolver for a zod schema: runs `safeParse`, returns the parsed (trimmed, transformed) values
 * or one error per field (the first message of that field). Stands in for `@hookform/resolvers` until the owner approves
 * that library (docs/WAITING_ON_USER.md A7).
 */
export function zodResolver<S extends z.ZodType<FieldValues, FieldValues>>(
  schema: S,
): Resolver<z.input<S>, unknown, z.output<S>> {
  return (values) => {
    const result = schema.safeParse(values);
    if (result.success) {
      return { values: result.data, errors: {} };
    }
    const errors: Errors = {};
    for (const issue of result.error.issues) {
      setError(errors, issue.path.length > 0 ? issue.path : ['root'], issue.message, issue.code);
    }
    return { values: {}, errors: errors as FieldErrors<z.input<S>> };
  };
}
