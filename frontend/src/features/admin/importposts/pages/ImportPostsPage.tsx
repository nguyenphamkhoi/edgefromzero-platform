import { Alert, Button, Progress, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState, type ChangeEvent } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { GENERIC_ERROR_MESSAGE } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useImportFinished, useImportPost, useImportSeries } from '../api';
import { BundleReadError, readBundle, type LoadedBundle } from '../bundle';
import type { ImportOutcome, ImportRow, ImportedTopic, PostImportResult, SeriesImportItem } from '../types';

/** The outcomes a real import sends a post for; `UNCHANGED` and `REFUSED` stay out. */
const WRITES: ReadonlySet<ImportRow['outcome']> = new Set<ImportOutcome>(['CREATED', 'UPDATED', 'DRAFTED']);

const OUTCOMES: readonly ImportRow['outcome'][] = ['CREATED', 'UPDATED', 'UNCHANGED', 'DRAFTED', 'REFUSED', 'ERROR'];

const OUTCOME_COLORS: Record<ImportRow['outcome'], string> = {
  CREATED: 'green',
  UPDATED: 'blue',
  UNCHANGED: 'default',
  DRAFTED: 'gold',
  REFUSED: 'red',
  ERROR: 'red',
};

type Phase = 'idle' | 'dry-run' | 'checked' | 'importing' | 'imported';

function failureReason(error: unknown): string {
  if (error instanceof ApiError && error.status === 413) {
    return 'Too large to upload: the post with its images is over the 60 MB limit.';
  }
  return error instanceof ApiError ? error.message : GENERIC_ERROR_MESSAGE;
}

function seriesRow(item: SeriesImportItem): ImportRow {
  return { key: `series:${item.slug}`, kind: 'Series', topics: [], ...item };
}

function postRow(result: PostImportResult): ImportRow {
  const { slug, outcome, reasons, warnings, topics } = result;
  return { key: `post:${slug}`, kind: 'Post', slug, outcome, reasons, warnings, topics };
}

function errorRow(kind: ImportRow['kind'], slug: string, error: unknown): ImportRow {
  const key = `${kind === 'Series' ? 'series' : 'post'}:${slug}`;
  return { key, kind, slug, outcome: 'ERROR', reasons: [failureReason(error)], warnings: [], topics: [] };
}

function TextList({ items }: { items: readonly string[] }) {
  if (items.length === 0) return null;
  return (
    <ul style={{ margin: 0, paddingLeft: 16 }}>
      {items.map((item, i) => (
        <li key={i}>{item}</li>
      ))}
    </ul>
  );
}

const columns: ColumnsType<ImportRow> = [
  { title: 'Type', dataIndex: 'kind' },
  { title: 'Slug', dataIndex: 'slug', render: (slug: string) => <Typography.Text code>{slug}</Typography.Text> },
  {
    title: 'Outcome',
    dataIndex: 'outcome',
    render: (outcome: ImportRow['outcome']) => <Tag color={OUTCOME_COLORS[outcome]}>{outcome}</Tag>,
  },
  { title: 'Reasons', dataIndex: 'reasons', render: (reasons: string[]) => <TextList items={reasons} /> },
  { title: 'Warnings', dataIndex: 'warnings', render: (warnings: string[]) => <TextList items={warnings} /> },
  {
    title: 'Topics',
    dataIndex: 'topics',
    render: (topics: ImportedTopic[]) => topics.map((t) => t.name).join(', '),
  },
];

/** Marks the file input as a folder picker; React has no typed prop for `webkitdirectory`. */
function folderPicker(input: HTMLInputElement | null) {
  input?.setAttribute('webkitdirectory', '');
}

function ImportPostsContent() {
  const importSeries = useImportSeries();
  const importPost = useImportPost();
  const finished = useImportFinished();
  const [loaded, setLoaded] = useState<LoadedBundle | null>(null);
  const [readError, setReadError] = useState<string | null>(null);
  const [phase, setPhase] = useState<Phase>('idle');
  const [rows, setRows] = useState<ImportRow[]>([]);
  const [dryRows, setDryRows] = useState<ImportRow[]>([]);
  const [progress, setProgress] = useState<{ done: number; total: number } | null>(null);
  const running = phase === 'dry-run' || phase === 'importing';

  async function pickFolder(event: ChangeEvent<HTMLInputElement>) {
    const files = Array.from(event.target.files ?? []);
    setLoaded(null);
    setRows([]);
    setDryRows([]);
    setPhase('idle');
    setProgress(null);
    setReadError(null);
    if (files.length === 0) return;
    try {
      setLoaded(await readBundle(files));
    } catch (error) {
      setReadError(error instanceof BundleReadError ? error.message : 'The folder could not be read.');
    }
  }

  /** Sends the Series, then the given posts one at a time; one failed request becomes an error row. */
  async function run(
    bundle: LoadedBundle,
    dryRun: boolean,
    posts: LoadedBundle['bundle']['posts'],
    start: ImportRow[],
  ): Promise<ImportRow[]> {
    let current = start;
    const put = (row: ImportRow) => {
      const at = current.findIndex((r) => r.key === row.key);
      current = at < 0 ? [...current, row] : current.map((r, i) => (i === at ? row : r));
      setRows(current);
    };
    const total = 1 + posts.length;
    setProgress({ done: 0, total });
    const { series } = bundle.bundle;
    try {
      const result = await importSeries.mutateAsync({ dryRun, series });
      result.items.forEach((item) => put(seriesRow(item)));
    } catch (error) {
      series.forEach((s) => put(errorRow('Series', s.slug, error)));
    }
    setProgress({ done: 1, total });
    for (const [i, post] of posts.entries()) {
      try {
        put(postRow(await importPost.mutateAsync({ post, dryRun, images: dryRun ? [] : bundle.imagesOf(post) })));
      } catch (error) {
        put(errorRow('Post', post.slug, error));
      }
      setProgress({ done: i + 2, total });
    }
    return current;
  }

  async function dryRun() {
    if (!loaded) return;
    setPhase('dry-run');
    setRows([]);
    const result = await run(loaded, true, loaded.bundle.posts, []);
    setDryRows(result);
    setPhase('checked');
  }

  async function runImport() {
    if (!loaded) return;
    setPhase('importing');
    const send = new Set(dryRows.filter((r) => r.kind === 'Post' && WRITES.has(r.outcome)).map((r) => r.slug));
    // Posts that are not sent keep their dry-run row; the Series rows are replaced by the real ones.
    const kept = dryRows.filter((r) => r.kind === 'Post');
    setRows(kept);
    await run(
      loaded,
      false,
      loaded.bundle.posts.filter((p) => send.has(p.slug)),
      kept,
    );
    setPhase('imported');
    await finished();
  }

  const counts = OUTCOMES.map((outcome) => ({ outcome, count: rows.filter((r) => r.outcome === outcome).length }));
  const ordered = [...rows.filter((r) => r.kind === 'Series'), ...orderPosts(rows, loaded)];

  return (
    <Space orientation="vertical" size="middle" style={{ width: '100%' }}>
      <Typography.Paragraph>
        Pick the folder the import script wrote (the one that holds <Typography.Text code>bundle.json</Typography.Text>
        ). Run a dry run first: it checks every Series and post and writes nothing. The import then sends the Series and
        every post whose dry-run outcome is CREATED, UPDATED or DRAFTED, with its images.
      </Typography.Paragraph>
      <label>
        Import bundle folder{' '}
        <input type="file" ref={folderPicker} multiple disabled={running} onChange={(e) => void pickFolder(e)} />
      </label>
      {readError && <Alert type="error" showIcon title={readError} />}
      {loaded && (
        <Typography.Text>
          {loaded.bundle.series.length} series and {loaded.bundle.posts.length} posts
          {loaded.bundle.sourceCommit ? ` from commit ${loaded.bundle.sourceCommit.slice(0, 12)}` : ''}.
        </Typography.Text>
      )}
      <Space>
        <Button disabled={!loaded || running} loading={phase === 'dry-run'} onClick={() => void dryRun()}>
          Dry run
        </Button>
        <Button
          type="primary"
          disabled={phase !== 'checked'}
          loading={phase === 'importing'}
          onClick={() => void runImport()}
        >
          Import
        </Button>
      </Space>
      {progress && (
        <Progress
          percent={Math.round((progress.done * 100) / progress.total)}
          aria-label={phase === 'importing' || phase === 'imported' ? 'Import progress' : 'Dry run progress'}
        />
      )}
      {phase === 'imported' && <Alert type="success" showIcon title="The import has finished." />}
      {rows.length > 0 && (
        <>
          <Space wrap aria-label="Outcome counts">
            {counts.map(({ outcome, count }) => (
              <Tag key={outcome} color={OUTCOME_COLORS[outcome]}>
                {outcome} {count}
              </Tag>
            ))}
          </Space>
          <Table<ImportRow> rowKey="key" columns={columns} dataSource={ordered} pagination={false} size="small" />
        </>
      )}
    </Space>
  );
}

/** Post rows in the bundle's order, whatever order the requests answered in. */
function orderPosts(rows: readonly ImportRow[], loaded: LoadedBundle | null): ImportRow[] {
  const posts = rows.filter((r) => r.kind === 'Post');
  if (!loaded) return posts;
  const position = new Map(loaded.bundle.posts.map((p, i) => [p.slug, i] as const));
  return posts.sort((a, b) => (position.get(a.slug) ?? 0) - (position.get(b.slug) ?? 0));
}

export function ImportPostsPage() {
  usePageTitle('Import posts');
  return (
    <>
      <Typography.Title level={2}>Import posts</Typography.Title>
      <Can perm="POST_PUBLISH" fallback={<Alert type="warning" showIcon title="You may not import posts." />}>
        <ImportPostsContent />
      </Can>
    </>
  );
}
