import { lazy, Suspense } from 'react';
import { PageSpinner } from '../components/PageSpinner';
import type { RichTextEditorProps } from './editor/RichTextEditor';

// The editor chunk (TipTap) is fetched only when an editing page renders this; a type import is erased from the bundle.
const Editor = lazy(() => import('./editor/RichTextEditor'));

/** `RichTextEditor` behind a lazy import, for the admin editor pages and the forum composer (FRM-03). */
export function LazyRichTextEditor(props: RichTextEditorProps) {
  return (
    <Suspense fallback={<PageSpinner />}>
      <Editor {...props} />
    </Suspense>
  );
}
