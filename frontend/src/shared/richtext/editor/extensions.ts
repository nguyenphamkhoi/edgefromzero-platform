import { Extension, Node, type Attributes, type Extensions } from '@tiptap/core';
import { Image } from '@tiptap/extension-image';
import { Link } from '@tiptap/extension-link';
import { TableKit } from '@tiptap/extension-table';
import { Plugin, PluginKey } from '@tiptap/pm/state';
import { StarterKit } from '@tiptap/starter-kit';
import { POST_IMAGE_SRC } from '../images';
import { parseYouTubeId, YOUTUBE_ID } from '../youtube';

export type EditorVariant = 'post' | 'forum';

export const CALLOUT_KINDS = ['note', 'warning', 'tip'] as const;
export type CalloutKind = (typeof CALLOUT_KINDS)[number];

const SAFE_LINK = /^(https?:|mailto:)/i;

/**
 * `<div data-youtube-id="<11 chars>"></div>`, the stored YouTube placeholder (ADR 0009). In the editor it shows as a
 * labelled box; a pasted YouTube link (the whole clipboard text) becomes this node.
 */
export const YouTube = Node.create({
  name: 'youtube',
  group: 'block',
  atom: true,
  draggable: true,

  addAttributes() {
    return {
      id: {
        default: null,
        parseHTML: (element) => element.getAttribute('data-youtube-id'),
        renderHTML: (attributes) => ({ 'data-youtube-id': attributes.id as string }),
      },
    };
  },

  parseHTML() {
    return [
      {
        tag: 'div[data-youtube-id]',
        getAttrs: (element) => (YOUTUBE_ID.test(element.getAttribute('data-youtube-id') ?? '') ? null : false),
      },
    ];
  },

  renderHTML({ HTMLAttributes }) {
    return ['div', HTMLAttributes];
  },

  addNodeView() {
    return ({ node }) => {
      const dom = document.createElement('div');
      dom.setAttribute('data-youtube-id', String(node.attrs.id));
      dom.setAttribute('contenteditable', 'false');
      dom.textContent = `YouTube video ${String(node.attrs.id)} (loads on click for readers)`;
      Object.assign(dom.style, { border: '1px dashed #999', padding: '12px', margin: '8px 0', background: '#fafafa' });
      return { dom };
    };
  },

  addProseMirrorPlugins() {
    const type = this.type;
    return [
      new Plugin({
        key: new PluginKey('youtubePaste'),
        props: {
          handlePaste: (view, event) => {
            const text = event.clipboardData?.getData('text/plain')?.trim();
            if (!text || !/^https?:\/\//i.test(text)) return false;
            const id = parseYouTubeId(text);
            if (!id) return false;
            view.dispatch(view.state.tr.replaceSelectionWith(type.create({ id })).scrollIntoView());
            return true;
          },
        },
      }),
    ];
  },
});

/** `<div data-callout="note|warning|tip">`: a boxed note around blocks (the old blog's `> **Note:**`). */
export const Callout = Node.create({
  name: 'callout',
  group: 'block',
  content: 'block+',
  defining: true,

  addAttributes() {
    return {
      kind: {
        default: 'note',
        parseHTML: (element) => element.getAttribute('data-callout'),
        renderHTML: (attributes) => ({ 'data-callout': attributes.kind as string }),
      },
    };
  },

  parseHTML() {
    return [
      {
        tag: 'div[data-callout]',
        getAttrs: (element) =>
          (CALLOUT_KINDS as readonly string[]).includes(element.getAttribute('data-callout') ?? '') ? null : false,
      },
    ];
  },

  renderHTML({ HTMLAttributes }) {
    return ['div', HTMLAttributes, 0];
  },
});

/**
 * `blockquote[data-quote][data-quote-link]`, a forum Quote block (FRM-04): the editor keeps both attributes so a quote
 * survives an edit; the server checks their values.
 */
export const QuoteAttributes = Extension.create({
  name: 'quoteAttributes',

  addGlobalAttributes() {
    return [
      {
        types: ['blockquote'],
        attributes: {
          quote: {
            default: null,
            parseHTML: (element) => element.getAttribute('data-quote'),
            renderHTML: (attributes) => (attributes.quote ? { 'data-quote': attributes.quote as string } : {}),
          },
          quoteLink: {
            default: null,
            parseHTML: (element) => element.getAttribute('data-quote-link'),
            renderHTML: (attributes) =>
              attributes.quoteLink ? { 'data-quote-link': attributes.quoteLink as string } : {},
          },
        },
      },
    ];
  },
});

/**
 * CMS-07: a post holds only post images (`/media/content/…`); any other `<img>`, pasted from another page for example, is
 * dropped by the editor instead of being refused by the server on save.
 */
const PostImage = Image.extend({
  parseHTML() {
    return [
      {
        tag: 'img[src]',
        getAttrs: (element) => (POST_IMAGE_SRC.test(element.getAttribute('src') ?? '') ? null : false),
      },
    ];
  },
});

/** A link that keeps only `href`: no `target`, `rel`, `class` or `title` (ADR 0009; the forum's `rel` is the server's). */
const SafeLink = Link.extend({
  addAttributes() {
    const inherited = (this.parent?.() ?? {}) as Attributes;
    return { href: inherited.href ?? { default: null } };
  },
});

/**
 * The editor's extensions. Both variants produce only ADR 0009's allowlist; the server sanitizes again. `post` adds
 * headings (h2–h4), tables, callouts and YouTube; `forum` keeps paragraphs, marks, lists, quotes (with the Quote block's
 * author and link, FRM-04), code and links (FRM-03 adds its trust-level gates). Images are parsed so stored ones
 * survive an edit; the editor's upload inserts one (CMS-07), and `post` keeps only post images.
 */
export function editorExtensions(variant: EditorVariant): Extensions {
  const post = variant === 'post';
  const extensions: Extensions = [
    StarterKit.configure({
      heading: post ? { levels: [2, 3, 4] } : false,
      link: false,
      codeBlock: { HTMLAttributes: { class: null } },
    }),
    SafeLink.configure({
      openOnClick: false,
      autolink: true,
      defaultProtocol: 'https',
      protocols: ['http', 'https', 'mailto'],
      isAllowedUri: (url) => SAFE_LINK.test(url),
      HTMLAttributes: { target: null, rel: null, class: null },
    }),
    (post ? PostImage : Image).configure({ inline: false, allowBase64: false }),
  ];
  if (post) extensions.push(TableKit.configure({ table: { resizable: false } }), Callout, YouTube);
  else extensions.push(QuoteAttributes);
  return extensions;
}
