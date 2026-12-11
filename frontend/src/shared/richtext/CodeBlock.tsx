import { useEffect, useState } from 'react';

interface CodeBlockProps {
  code: string;
  /** The language of `<code class="language-x">`, shown as a label (no syntax colours until a highlighter is approved). */
  language?: string;
}

/** A code block in monospace with a copy button (ADR 0009). */
export function CodeBlock({ code, language }: CodeBlockProps) {
  const [state, setState] = useState<'idle' | 'copied' | 'failed'>('idle');

  useEffect(() => {
    if (state === 'idle') return;
    const timer = setTimeout(() => setState('idle'), 2000);
    return () => clearTimeout(timer);
  }, [state]);

  function copy() {
    if (!navigator.clipboard) {
      setState('failed');
      return;
    }
    navigator.clipboard.writeText(code).then(
      () => setState('copied'),
      () => setState('failed'),
    );
  }

  return (
    <div style={{ position: 'relative', margin: '16px 0' }}>
      <button
        type="button"
        onClick={copy}
        style={{ position: 'absolute', top: 8, right: 8, fontSize: 12, cursor: 'pointer' }}
        aria-label={language ? `Copy ${language} code` : 'Copy code'}
      >
        {state === 'copied' ? 'Copied' : state === 'failed' ? 'Copy failed' : 'Copy'}
      </button>
      <span
        role="status"
        style={{ position: 'absolute', width: 1, height: 1, overflow: 'hidden', clip: 'rect(0 0 0 0)' }}
      >
        {state === 'copied' ? 'Code copied to the clipboard.' : ''}
      </span>
      <pre style={{ overflowX: 'auto', padding: '16px', paddingTop: 40, background: '#f5f5f5', borderRadius: 6 }}>
        <code className={language ? `language-${language}` : undefined}>{code}</code>
      </pre>
    </div>
  );
}
