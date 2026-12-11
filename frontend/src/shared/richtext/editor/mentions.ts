import { Extension } from '@tiptap/core';
import { PluginKey } from '@tiptap/pm/state';
import { Suggestion, exitSuggestion, type SuggestionProps } from '@tiptap/suggestion';

/** A Member the `@` list offers (FRM-05): the public fields of `GET /api/v1/public/members?prefix=`. */
export interface MentionCandidate {
  handle: string;
  displayName: string;
  avatarUrl?: string | null;
}

/** Answers the Members whose handle starts with the prefix (2–20 of `[A-Za-z0-9_]`). */
export type MentionSource = (prefix: string) => Promise<MentionCandidate[]>;

/** No request below this many characters after the `@` (FRM-05 §6). */
export const MENTION_MIN_QUERY = 2;
/** The wait after the last key before the list is asked for (FRM-05 §6). */
export const MENTION_DEBOUNCE_MS = 200;
/** The most Members the list shows. */
const MENTION_LIMIT = 8;

const PREFIX = /^[A-Za-z0-9_]{2,20}$/;

/** An open `@` query: what the list shows and how to pick a Member. */
export interface MentionSession {
  items: MentionCandidate[];
  rect: DOMRect | null;
  select: (handle: string) => void;
}

export interface MentionState {
  session: MentionSession | null;
  /** The index of the highlighted option. */
  active: number;
}

/**
 * Carries the suggestion plugin's state to the React list (`MentionList`) and the list's keys back: the plugin is
 * created once with the editor, the list subscribes with `useSyncExternalStore`.
 */
export class MentionChannel {
  private state: MentionState = { session: null, active: 0 };
  private readonly listeners = new Set<() => void>();

  readonly subscribe = (listener: () => void) => {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  };

  readonly snapshot = (): MentionState => this.state;

  show(session: MentionSession | null) {
    this.set({ session, active: 0 });
  }

  /** Arrow keys move, Enter or Tab picks; answers whether the key was used. */
  keyDown(key: string): boolean {
    const { session, active } = this.state;
    const items = session?.items ?? [];
    if (!session || items.length === 0) return false;
    if (key === 'ArrowDown' || key === 'ArrowUp') {
      const step = key === 'ArrowDown' ? 1 : -1;
      this.set({ session, active: (active + step + items.length) % items.length });
      return true;
    }
    if (key === 'Enter' || key === 'Tab') {
      session.select(items[Math.min(active, items.length - 1)]!.handle);
      return true;
    }
    return false;
  }

  private set(state: MentionState) {
    this.state = state;
    this.listeners.forEach((listener) => listener());
  }
}

const MENTION_KEY = new PluginKey('mentionSuggestion');

/**
 * The `@` autocomplete of the forum editor (TipTap's suggestion utility, plan decision 5). Picking a Member inserts
 * the plain text `@handle `: only the server turns it into a profile link, when the post is saved.
 */
export function mentionSuggestion(source: MentionSource, channel: MentionChannel) {
  return Extension.create({
    name: 'mentionSuggestion',

    addProseMirrorPlugins() {
      return [
        Suggestion<MentionCandidate, { handle: string }>({
          editor: this.editor,
          pluginKey: MENTION_KEY,
          char: '@',
          minQueryLength: MENTION_MIN_QUERY,
          debounce: MENTION_DEBOUNCE_MS,
          items: async ({ query }) => (PREFIX.test(query) ? (await source(query)).slice(0, MENTION_LIMIT) : []),
          command: ({ editor, range, props }) => {
            editor.chain().focus().insertContentAt(range, `@${props.handle} `).run();
          },
          render: () => {
            const session = (props: SuggestionProps<MentionCandidate, { handle: string }>): MentionSession => ({
              items: props.items,
              rect: props.clientRect?.() ?? null,
              select: (handle) => props.command({ handle }),
            });
            return {
              onStart: (props) => channel.show(session(props)),
              onUpdate: (props) => channel.show(session(props)),
              onExit: () => channel.show(null),
              onKeyDown: ({ event, view }) => {
                if (event.key === 'Escape') {
                  exitSuggestion(view, MENTION_KEY);
                  return true;
                }
                return channel.keyDown(event.key);
              },
            };
          },
        }),
      ];
    },
  });
}
