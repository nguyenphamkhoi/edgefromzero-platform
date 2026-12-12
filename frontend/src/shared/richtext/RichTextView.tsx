import { createElement, useMemo, type CSSProperties, type ReactNode } from 'react';
import { CodeBlock } from './CodeBlock';
import { isQuote } from './quote';
import { YOUTUBE_ID } from './youtube';
import { YouTubeLite } from './YouTubeLite';

/** The tags of ADR 0009's allowlist that are rendered as themselves (`div`, `pre` and `code` are handled below). */
const PLAIN_TAGS = new Set([
  'p',
  'h2',
  'h3',
  'h4',
  'strong',
  'em',
  'u',
  's',
  'ul',
  'ol',
  'li',
  'blockquote',
  'code',
  'br',
  'hr',
  'table',
  'thead',
  'tbody',
  'tr',
  'th',
  'td',
]);

/** Tags dropped with everything inside them; any other unknown tag is unwrapped (its content kept), like the sanitizer. */
const DROPPED_TAGS = new Set([
  'script',
  'style',
  'iframe',
  'object',
  'embed',
  'svg',
  'math',
  'template',
  'noscript',
  'textarea',
  'select',
  'button',
  'form',
  'input',
]);

const CALLOUTS = {
  note: { label: 'Note', border: '#1677ff', background: '#e6f4ff' },
  warning: { label: 'Warning', border: '#faad14', background: '#fffbe6' },
  tip: { label: 'Tip', border: '#52c41a', background: '#f6ffed' },
} as const;

type CalloutKind = keyof typeof CALLOUTS;

function isCallout(kind: string | null): kind is CalloutKind {
  return kind !== null && Object.hasOwn(CALLOUTS, kind);
}

const SAFE_HREF = /^(https?:|mailto:)/i;
const MENTION_HREF = /^\/members\/[a-z0-9_]{3,20}$/;
const LANGUAGE = /(?:^|\s)language-([A-Za-z0-9_+#.-]+)/;

/** What a page may change about an `h2` or `h3` (CMS-12's table of contents): the rendered children come in. */
export interface HeadingSlot {
  tag: 'h2' | 'h3';
  /** The heading's place among the `h2` and `h3` of the body, from 0, in document order. */
  index: number;
  key: string;
  children: ReactNode[];
}

interface RenderContext {
  renderHeading?: (heading: HeadingSlot) => ReactNode;
  headings: number;
}

function children(node: Node, key: string, ctx: RenderContext): ReactNode[] {
  return Array.from(node.childNodes).map((child, index) => render(child, `${key}.${index}`, ctx));
}

function render(node: Node, key: string, ctx: RenderContext): ReactNode {
  if (node.nodeType === Node.TEXT_NODE) return node.textContent;
  if (node.nodeType !== Node.ELEMENT_NODE) return null;
  const element = node as Element;
  const tag = element.tagName.toLowerCase();
  if (DROPPED_TAGS.has(tag)) return null;

  if (tag === 'div') {
    const youtube = element.getAttribute('data-youtube-id');
    if (youtube !== null) return YOUTUBE_ID.test(youtube) ? <YouTubeLite key={key} id={youtube} /> : null;
    const kind = element.getAttribute('data-callout');
    if (isCallout(kind)) {
      const style: CSSProperties = {
        borderLeft: `4px solid ${CALLOUTS[kind].border}`,
        background: CALLOUTS[kind].background,
        padding: '8px 16px',
        margin: '16px 0',
        borderRadius: 4,
      };
      return (
        <aside key={key} data-callout={kind} aria-label={CALLOUTS[kind].label} style={style}>
          {children(element, key, ctx)}
        </aside>
      );
    }
    return children(element, key, ctx);
  }
  if (tag === 'blockquote') {
    const handle = element.getAttribute('data-quote');
    const link = element.getAttribute('data-quote-link');
    if (isQuote(handle, link)) {
      return (
        <blockquote key={key} data-quote={handle}>
          <div>
            <a href={link ?? undefined}>{handle} wrote:</a>
          </div>
          {children(element, key, ctx)}
        </blockquote>
      );
    }
  }
  if (tag === 'pre') {
    const code = element.querySelector(':scope > code');
    const language = code?.getAttribute('class')?.match(LANGUAGE)?.[1];
    return <CodeBlock key={key} code={(code ?? element).textContent ?? ''} language={language} />;
  }
  if (tag === 'a') {
    const href = element.getAttribute('href')?.trim();
    const rel = element.getAttribute('rel');
    // FRM-05: a mention the server linked points at the Member's profile, the only relative link allowed.
    const mention = element.hasAttribute('data-mention') && !!href && MENTION_HREF.test(href);
    return (
      <a
        key={key}
        href={href && (mention || SAFE_HREF.test(href)) ? href : undefined}
        rel={rel ?? undefined}
        data-mention={mention ? '' : undefined}
      >
        {children(element, key, ctx)}
      </a>
    );
  }
  if (tag === 'img') {
    const src = element.getAttribute('src');
    if (!src?.startsWith('/media/')) return null;
    return (
      <img
        key={key}
        src={src}
        alt={element.getAttribute('alt') ?? ''}
        loading="lazy"
        style={{ maxWidth: '100%', height: 'auto' }}
      />
    );
  }
  if ((tag === 'h2' || tag === 'h3') && ctx.renderHeading) {
    const index = ctx.headings++;
    return ctx.renderHeading({ tag, index, key, children: children(element, key, ctx) });
  }
  if (PLAIN_TAGS.has(tag)) {
    return tag === 'br' || tag === 'hr'
      ? createElement(tag, { key })
      : createElement(tag, { key }, ...children(element, key, ctx));
  }
  return children(element, key, ctx);
}

interface RichTextViewProps {
  /** HTML the server sanitized on save (ADR 0009); rendered through the same allowlist again, never as raw HTML. */
  html: string;
  className?: string;
  /** Renders each `h2` and `h3` instead of the plain tag (a stable function: it is a memo dependency). */
  renderHeading?: (heading: HeadingSlot) => ReactNode;
}

/**
 * The one way server HTML reaches the page: parsed inert with `DOMParser` and rebuilt as React elements from the
 * allowlist, so nothing outside it is rendered. YouTube placeholders become `YouTubeLite`, code blocks `CodeBlock`,
 * `div[data-callout]` a labelled aside, and a forum Quote block (FRM-04) shows its author with a link to the quoted post.
 */
export function RichTextView({ html, className, renderHeading }: RichTextViewProps) {
  const content = useMemo(() => {
    const body = new DOMParser().parseFromString(html, 'text/html').body;
    return children(body, 'r', { renderHeading, headings: 0 });
  }, [html, renderHeading]);
  return <div className={className}>{content}</div>;
}
