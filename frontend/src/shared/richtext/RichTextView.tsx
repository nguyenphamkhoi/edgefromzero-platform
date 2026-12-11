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
const LANGUAGE = /(?:^|\s)language-([A-Za-z0-9_+#.-]+)/;

function children(node: Node, key: string): ReactNode[] {
  return Array.from(node.childNodes).map((child, index) => render(child, `${key}.${index}`));
}

function render(node: Node, key: string): ReactNode {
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
          {children(element, key)}
        </aside>
      );
    }
    return children(element, key);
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
          {children(element, key)}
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
    const href = element.getAttribute('href');
    const rel = element.getAttribute('rel');
    return (
      <a key={key} href={href && SAFE_HREF.test(href.trim()) ? href.trim() : undefined} rel={rel ?? undefined}>
        {children(element, key)}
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
  if (PLAIN_TAGS.has(tag)) {
    return tag === 'br' || tag === 'hr'
      ? createElement(tag, { key })
      : createElement(tag, { key }, ...children(element, key));
  }
  return children(element, key);
}

interface RichTextViewProps {
  /** HTML the server sanitized on save (ADR 0009); rendered through the same allowlist again, never as raw HTML. */
  html: string;
  className?: string;
}

/**
 * The one way server HTML reaches the page: parsed inert with `DOMParser` and rebuilt as React elements from the
 * allowlist, so nothing outside it is rendered. YouTube placeholders become `YouTubeLite`, code blocks `CodeBlock`,
 * `div[data-callout]` a labelled aside, and a forum Quote block (FRM-04) shows its author with a link to the quoted post.
 */
export function RichTextView({ html, className }: RichTextViewProps) {
  const content = useMemo(() => {
    const body = new DOMParser().parseFromString(html, 'text/html').body;
    return children(body, 'r');
  }, [html]);
  return <div className={className}>{content}</div>;
}
