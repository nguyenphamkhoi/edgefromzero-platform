import type { ReactionKind, Reactions, ThreadPeriod } from './types';

/** The five Reactions in the set's fixed order (FRM-06): the sign shown and the name read by screen readers. */
export const REACTION_KINDS: readonly { kind: ReactionKind; sign: string; name: string }[] = [
  { kind: 'thumbs_up', sign: '👍', name: 'Thumbs up' },
  { kind: 'heart', sign: '❤️', name: 'Heart' },
  { kind: 'target', sign: '🎯', name: 'On target' },
  { kind: 'bulb', sign: '💡', name: 'Insightful' },
  { kind: 'laugh', sign: '😂', name: 'Funny' },
];

/** The periods of the Top tab, the server's default (`week`) first. */
export const THREAD_PERIODS: readonly { value: ThreadPeriod; label: string }[] = [
  { value: 'week', label: 'This week' },
  { value: 'month', label: 'This month' },
  { value: 'year', label: 'This year' },
  { value: 'all', label: 'All time' },
];

/** The period named by `?period=`, or the default `week` when it names none of the four. */
export function threadPeriod(value: string | null): ThreadPeriod {
  return THREAD_PERIODS.find((p) => p.value === value)?.value ?? 'week';
}

/**
 * The Reactions after the caller toggles `kind`, as the server will answer them: the kind is added with its count raised
 * when the caller did not hold it, taken back with its count lowered when they did. Used for the optimistic update.
 */
export function toggled(reactions: Reactions, kind: ReactionKind): Reactions {
  const held = reactions.mine.includes(kind);
  const count = reactions.counts[kind] + (held ? -1 : 1);
  const mine = held
    ? reactions.mine.filter((k) => k !== kind)
    : REACTION_KINDS.map((r) => r.kind).filter((k) => k === kind || reactions.mine.includes(k));
  return { counts: { ...reactions.counts, [kind]: Math.max(0, count) }, mine };
}
