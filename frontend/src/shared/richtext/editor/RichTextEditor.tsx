import { EditorContent, useEditor, type Editor } from '@tiptap/react';
import { Button, Progress, Space, Tooltip } from 'antd';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { IMAGE_TYPES, imageFileProblem } from '../images';
import { parseYouTubeId } from '../youtube';
import { AltTextDialog } from './AltTextDialog';
import { CALLOUT_KINDS, editorExtensions, type EditorVariant } from './extensions';
import { MentionList } from './MentionList';
import { MentionChannel, mentionSuggestion, type MentionSource } from './mentions';

/**
 * CMS-07: uploads one image (the page's API hook) and answers its public address; `onProgress` takes 0 to 100. A
 * rejection's `message` is shown to the author.
 */
export type ImageUploader = (file: File, onProgress: (percent: number) => void) => Promise<{ url: string }>;

export interface RichTextEditorProps {
  /** The HTML loaded when the editor mounts; remount it (a `key`) to load other content. */
  value: string;
  /** Called with the editor's HTML after every change (`''` for an empty document). */
  onChange: (html: string) => void;
  /** `post` for the CMS editor, `forum` for the composer (FRM-03). */
  variant: EditorVariant;
  /** The accessible name of the editing area. */
  label: string;
  id?: string;
  invalid?: boolean;
  /** The id of the element with the field's help or error text. */
  describedBy?: string;
  /** With it, the Image tool, paste and drop upload images (CMS-07); without it, images cannot be added. */
  uploadImage?: ImageUploader;
  /** With it, typing `@` and two characters offers Members to mention (FRM-05); read when the editor mounts. */
  suggestMembers?: MentionSource;
}

const SAFE_LINK = /^(https?:\/\/|mailto:)/i;

const STYLES = `
.rte-content .ProseMirror { min-height: 240px; padding: 12px; outline: none; }
.rte-content .ProseMirror:focus-visible { box-shadow: inset 0 0 0 2px #1677ff; }
.rte-content div[data-callout] { border-left: 4px solid #1677ff; background: #e6f4ff; padding: 4px 12px; margin: 8px 0; }
.rte-content div[data-callout="warning"] { border-color: #faad14; background: #fffbe6; }
.rte-content div[data-callout="tip"] { border-color: #52c41a; background: #f6ffed; }
.rte-content pre { background: #f5f5f5; padding: 12px; border-radius: 6px; overflow-x: auto; }
.rte-content table { border-collapse: collapse; }
.rte-content th, .rte-content td { border: 1px solid #d9d9d9; padding: 4px 8px; min-width: 60px; }
.rte-content blockquote { border-left: 3px solid #d9d9d9; margin-left: 0; padding-left: 12px; color: #555; }
.rte-content img { max-width: 100%; height: auto; }
.rte-content img:not([alt]), .rte-content img[alt=""] { outline: 3px solid #ff4d4f; outline-offset: 2px; }
.rte-content img.ProseMirror-selectednode { box-shadow: 0 0 0 3px #1677ff; }
`;

interface ToolProps {
  label: string;
  active?: boolean;
  disabled?: boolean;
  onClick: () => void;
  children: ReactNode;
}

function Tool({ label, active, disabled, onClick, children }: ToolProps) {
  return (
    <Tooltip title={label}>
      <Button
        size="small"
        type={active ? 'primary' : 'default'}
        aria-label={label}
        aria-pressed={active === undefined ? undefined : active}
        disabled={disabled}
        onMouseDown={(e) => e.preventDefault()}
        onClick={onClick}
      >
        {children}
      </Button>
    </Tooltip>
  );
}

interface ImageTools {
  pick: () => void;
  editAlt: () => void;
}

interface ToolbarProps {
  editor: Editor;
  variant: EditorVariant;
  notify: (m: string) => void;
  images?: ImageTools;
}

function Toolbar({ editor, variant, notify, images }: ToolbarProps) {
  const chain = () => editor.chain().focus();
  const post = variant === 'post';

  function editLink() {
    const current = editor.getAttributes('link').href as string | undefined;
    const answer = window.prompt('Link address (https://, http:// or mailto:)', current ?? 'https://');
    if (answer === null) return;
    const href = answer.trim();
    if (href === '') {
      chain().extendMarkRange('link').unsetLink().run();
    } else if (SAFE_LINK.test(href)) {
      chain().extendMarkRange('link').setLink({ href }).run();
    } else {
      notify('A link must start with https://, http:// or mailto:.');
    }
  }

  function addYouTube() {
    const answer = window.prompt('YouTube link or video id');
    if (answer === null) return;
    const id = parseYouTubeId(answer);
    if (id) chain().insertContent({ type: 'youtube', attrs: { id } }).run();
    else notify('That is not a YouTube link or an 11-character video id.');
  }

  return (
    <Space
      wrap
      size={4}
      role="toolbar"
      aria-label="Formatting"
      style={{ padding: 8, borderBottom: '1px solid #d9d9d9' }}
    >
      <Tool label="Bold" active={editor.isActive('bold')} onClick={() => chain().toggleBold().run()}>
        <strong>B</strong>
      </Tool>
      <Tool label="Italic" active={editor.isActive('italic')} onClick={() => chain().toggleItalic().run()}>
        <em>I</em>
      </Tool>
      <Tool label="Underline" active={editor.isActive('underline')} onClick={() => chain().toggleUnderline().run()}>
        <u>U</u>
      </Tool>
      <Tool label="Strikethrough" active={editor.isActive('strike')} onClick={() => chain().toggleStrike().run()}>
        <s>S</s>
      </Tool>
      <Tool label="Inline code" active={editor.isActive('code')} onClick={() => chain().toggleCode().run()}>
        {'</>'}
      </Tool>
      {post &&
        ([2, 3, 4] as const).map((level) => (
          <Tool
            key={level}
            label={`Heading ${level}`}
            active={editor.isActive('heading', { level })}
            onClick={() => chain().toggleHeading({ level }).run()}
          >
            H{level}
          </Tool>
        ))}
      <Tool label="Bullet list" active={editor.isActive('bulletList')} onClick={() => chain().toggleBulletList().run()}>
        • List
      </Tool>
      <Tool
        label="Numbered list"
        active={editor.isActive('orderedList')}
        onClick={() => chain().toggleOrderedList().run()}
      >
        1. List
      </Tool>
      <Tool label="Quote" active={editor.isActive('blockquote')} onClick={() => chain().toggleBlockquote().run()}>
        Quote
      </Tool>
      <Tool label="Code block" active={editor.isActive('codeBlock')} onClick={() => chain().toggleCodeBlock().run()}>
        Code
      </Tool>
      <Tool label="Link" active={editor.isActive('link')} onClick={editLink}>
        Link
      </Tool>
      <Tool label="Horizontal line" onClick={() => chain().setHorizontalRule().run()}>
        —
      </Tool>
      {post && (
        <>
          {CALLOUT_KINDS.map((kind) => (
            <Tool
              key={kind}
              label={`${kind[0]!.toUpperCase()}${kind.slice(1)} callout`}
              active={editor.isActive('callout', { kind })}
              onClick={() => chain().toggleWrap('callout', { kind }).run()}
            >
              {kind[0]!.toUpperCase() + kind.slice(1)}
            </Tool>
          ))}
          <Tool
            label="Table"
            disabled={editor.isActive('table')}
            onClick={() => chain().insertTable({ rows: 3, cols: 3, withHeaderRow: true }).run()}
          >
            Table
          </Tool>
          <Tool label="YouTube video" onClick={addYouTube}>
            YouTube
          </Tool>
        </>
      )}
      {images && (
        <>
          <Tool label="Image" onClick={images.pick}>
            Image
          </Tool>
          <Tool label="Edit image alt text" disabled={!editor.isActive('image')} onClick={images.editAlt}>
            Alt
          </Tool>
        </>
      )}
      <Tool label="Undo" disabled={!editor.can().undo()} onClick={() => chain().undo().run()}>
        Undo
      </Tool>
      <Tool label="Redo" disabled={!editor.can().redo()} onClick={() => chain().redo().run()}>
        Redo
      </Tool>
    </Space>
  );
}

/**
 * The rich-text editor (TipTap, ADR 0009), loaded only in the editor chunk: through `LazyRichTextEditor`, never by a
 * static import from the public side (the bundle check fails the build otherwise). Its HTML is never trusted: the server
 * sanitizes it on every save.
 */
export function RichTextEditor({
  value,
  onChange,
  variant,
  label,
  id,
  invalid,
  describedBy,
  uploadImage,
  suggestMembers,
}: RichTextEditorProps) {
  const [mentionChannel] = useState(() => new MentionChannel());
  const [notice, setNotice] = useState<string | undefined>();
  const [progress, setProgress] = useState<number | undefined>();
  const [altTarget, setAltTarget] = useState<{ src: string; alt: string } | undefined>();
  const fileInput = useRef<HTMLInputElement>(null);
  // Paste and drop handlers are fixed when the editor is created; they reach the current upload through this ref.
  const upload = useRef<((file: File) => void) | undefined>(undefined);

  function takeImages(files: FileList | null | undefined): boolean {
    const start = upload.current;
    const chosen = Array.from(files ?? []).filter((file) => file.type.startsWith('image/'));
    if (!start || chosen.length === 0) return false;
    chosen.forEach(start);
    return true;
  }

  const editor = useEditor({
    extensions: suggestMembers
      ? [...editorExtensions(variant), mentionSuggestion(suggestMembers, mentionChannel)]
      : editorExtensions(variant),
    content: value,
    shouldRerenderOnTransaction: true,
    editorProps: {
      attributes: {
        role: 'textbox',
        'aria-multiline': 'true',
        'aria-label': label,
        ...(id ? { id } : {}),
        ...(invalid ? { 'aria-invalid': 'true' } : {}),
        ...(describedBy ? { 'aria-describedby': describedBy } : {}),
      },
      handlePaste: (_view, event) => takeImages(event.clipboardData?.files),
      handleDrop: (_view, event) => takeImages((event as DragEvent).dataTransfer?.files),
    },
    onUpdate: ({ editor: current }) => {
      setNotice(undefined);
      onChange(current.isEmpty ? '' : current.getHTML());
    },
  });

  async function startUpload(file: File) {
    const problem = imageFileProblem(file);
    if (problem || !uploadImage) {
      setNotice(problem);
      return;
    }
    setNotice(undefined);
    setProgress(0);
    try {
      const { url } = await uploadImage(file, setProgress);
      editor
        .chain()
        .focus()
        .insertContent({ type: 'image', attrs: { src: url, alt: null } })
        .run();
      setAltTarget({ src: url, alt: '' });
    } catch (error) {
      setNotice(error instanceof Error && error.message ? error.message : 'The image could not be uploaded.');
    } finally {
      setProgress(undefined);
    }
  }

  useEffect(() => {
    upload.current = uploadImage ? (file) => void startUpload(file) : undefined;
  });

  /** Sets the alt text on every image node with the target's address (one uploaded image may be placed twice). */
  function saveAlt(alt: string) {
    const target = altTarget;
    setAltTarget(undefined);
    if (!target) return;
    const tr = editor.state.tr;
    editor.state.doc.descendants((node, pos) => {
      if (node.type.name === 'image' && node.attrs.src === target.src) {
        tr.setNodeMarkup(pos, undefined, { ...node.attrs, alt });
      }
    });
    editor.view.dispatch(tr);
  }

  const images: ImageTools | undefined = uploadImage
    ? {
        pick: () => fileInput.current?.click(),
        editAlt: () => {
          const attrs = editor.getAttributes('image');
          if (typeof attrs.src === 'string') setAltTarget({ src: attrs.src, alt: String(attrs.alt ?? '') });
        },
      }
    : undefined;

  return (
    <div
      className="rte"
      style={{ border: `1px solid ${invalid ? '#ff4d4f' : '#d9d9d9'}`, borderRadius: 6, background: '#fff' }}
    >
      <style>{STYLES}</style>
      <Toolbar editor={editor} variant={variant} notify={setNotice} images={images} />
      {uploadImage && (
        <>
          <input
            ref={fileInput}
            type="file"
            accept={IMAGE_TYPES.join(',')}
            hidden
            aria-label="Image file"
            onChange={(e) => {
              const file = e.target.files?.[0];
              e.target.value = '';
              if (file) void startUpload(file);
            }}
          />
          <div style={{ padding: '4px 12px', color: '#595959', fontSize: 12 }}>
            Images are public: never upload private material. Paste, drop or pick a PNG or JPEG (at most 10 MB).
          </div>
        </>
      )}
      {progress !== undefined && (
        <div style={{ padding: '0 12px' }}>
          <Progress percent={progress} size="small" aria-label="Uploading image" />
        </div>
      )}
      {notice && (
        <div role="alert" style={{ padding: '4px 12px', color: '#cf1322' }}>
          {notice}
        </div>
      )}
      <EditorContent editor={editor} className="rte-content" />
      {suggestMembers && <MentionList editor={editor} channel={mentionChannel} />}
      {altTarget && <AltTextDialog initial={altTarget.alt} onSave={saveAlt} onCancel={() => setAltTarget(undefined)} />}
    </div>
  );
}

export default RichTextEditor;
