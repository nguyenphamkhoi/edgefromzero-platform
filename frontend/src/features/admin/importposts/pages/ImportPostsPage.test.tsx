import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { ImportOutcome, PostImportResult, SeriesImportResult } from '../types';
import { ImportPostsPage } from './ImportPostsPage';

const admin = {
  id: 'u1',
  handle: 'root',
  displayName: 'Root',
  roles: ['ADMINISTRATOR'],
  perms: ['POST_PUBLISH'],
  mfa: true,
};

const SLUGS = ['new-post', 'same-post', 'refused-post', 'credit-post'] as const;

const DRY_OUTCOMES: Record<string, ImportOutcome> = {
  'new-post': 'CREATED',
  'same-post': 'UNCHANGED',
  'refused-post': 'REFUSED',
  'credit-post': 'DRAFTED',
};

function picked(path: string, content: string): File {
  const file = new File([content], path.split('/').pop() ?? path);
  Object.defineProperty(file, 'webkitRelativePath', { value: path });
  return file;
}

function bundleFiles(): File[] {
  const manifest = {
    formatVersion: 1,
    sourceCommit: '0123456789abcdef',
    series: [{ slug: 'trading-basics', yaml: 'title: Trading basics\n' }],
    posts: SLUGS.map((slug) => ({
      slug,
      frontmatter: `title: ${slug}\n`,
      html: '<article></article>',
      images: slug === 'new-post' ? [{ name: 'chart.png', ref: './chart.png', sha256: 'a'.repeat(64), bytes: 5 }] : [],
    })),
  };
  return [picked('bundle/bundle.json', JSON.stringify(manifest)), picked('bundle/posts/new-post/chart.png', 'image')];
}

function result(slug: string, outcome: ImportOutcome): PostImportResult {
  return {
    slug,
    outcome,
    postId: null,
    reasons: outcome === 'REFUSED' ? ['The post was edited here after the last import.'] : [],
    warnings: outcome === 'DRAFTED' ? ['A credit line was found.'] : [],
    topics: [{ name: 'Backtesting', slug: 'backtesting' }],
  };
}

interface PostCall {
  slug: string;
  dryRun: boolean;
  images: string[];
}

/** Mocks both endpoints; `failRealImport` makes the real import of that slug answer with the given error. */
function mockPost(failRealImport?: { slug: string; error: ApiError }) {
  const postCalls: PostCall[] = [];
  const seriesCalls: boolean[] = [];
  const spy = vi.spyOn(apiClient, 'post').mockImplementation(async (url: string, body?: unknown, config?: unknown) => {
    const dryRun = (config as { params?: { dryRun?: boolean } } | undefined)?.params?.dryRun;
    if (url.endsWith('/series')) {
      const request = body as { dryRun: boolean };
      seriesCalls.push(request.dryRun);
      const data: SeriesImportResult = {
        items: [{ slug: 'trading-basics', outcome: 'CREATED', reasons: [], warnings: [] }],
      };
      return { data };
    }
    const form = body as FormData;
    const post = JSON.parse(await (form.get('post') as Blob).text()) as { slug: string };
    const images = form.getAll('images').map((f) => (f as File).name);
    postCalls.push({ slug: post.slug, dryRun: dryRun === true, images });
    if (!dryRun && failRealImport?.slug === post.slug) throw failRealImport.error;
    return { data: result(post.slug, DRY_OUTCOMES[post.slug]!) };
  });
  return { spy, postCalls, seriesCalls };
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <ImportPostsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

async function pickAndDryRun() {
  const user = userEvent.setup();
  await user.upload(screen.getByLabelText('Import bundle folder'), bundleFiles());
  await screen.findByText(/1 series and 4 posts from commit 0123456789ab/);
  await user.click(screen.getByRole('button', { name: 'Dry run' }));
  await waitFor(() => expect(screen.getByRole('button', { name: 'Import' })).toBeEnabled());
  return user;
}

function rowOf(slug: string): HTMLElement {
  const row = screen.getByText(slug).closest('tr');
  if (!row) throw new Error(`no row for ${slug}`);
  return row;
}

describe('ImportPostsPage', () => {
  beforeEach(() => {
    useAuthStore.setState({ user: admin });
  });
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('lists the dry-run outcomes with their counts when the dry run has finished', async () => {
    const { postCalls, seriesCalls } = mockPost();
    renderPage();

    await pickAndDryRun();

    expect(seriesCalls).toEqual([true]);
    expect(postCalls.map((c) => [c.slug, c.dryRun, c.images.length])).toEqual(SLUGS.map((s) => [s, true, 0]));
    expect(within(rowOf('new-post')).getByText('CREATED')).toBeInTheDocument();
    expect(within(rowOf('refused-post')).getByText('The post was edited here after the last import.')).toBeVisible();
    expect(within(rowOf('credit-post')).getByText('A credit line was found.')).toBeVisible();
    expect(within(rowOf('same-post')).getByText('Backtesting')).toBeVisible();
    const counts = screen.getByLabelText('Outcome counts');
    expect(within(counts).getByText('CREATED 2')).toBeVisible();
    expect(within(counts).getByText('UNCHANGED 1')).toBeVisible();
    expect(within(counts).getByText('REFUSED 1')).toBeVisible();
    expect(within(counts).getByText('DRAFTED 1')).toBeVisible();
  });

  it('sends only CREATED, UPDATED and DRAFTED posts with their images when the import runs', async () => {
    const { postCalls, seriesCalls } = mockPost();
    renderPage();
    const user = await pickAndDryRun();

    await user.click(screen.getByRole('button', { name: 'Import' }));

    await screen.findByText('The import has finished.');
    expect(seriesCalls).toEqual([true, false]);
    const real = postCalls.filter((c) => !c.dryRun);
    expect(real).toEqual([
      { slug: 'new-post', dryRun: false, images: ['chart.png'] },
      { slug: 'credit-post', dryRun: false, images: [] },
    ]);
    expect(within(rowOf('same-post')).getByText('UNCHANGED')).toBeVisible();
    expect(within(rowOf('refused-post')).getByText('REFUSED')).toBeVisible();
  });

  it('shows an error row and goes on with the next post when a post answers 413', async () => {
    mockPost({ slug: 'new-post', error: new ApiError(413, '', 'Too large') });
    renderPage();
    const user = await pickAndDryRun();

    await user.click(screen.getByRole('button', { name: 'Import' }));

    await screen.findByText('The import has finished.');
    expect(within(rowOf('new-post')).getByText('ERROR')).toBeVisible();
    expect(within(rowOf('new-post')).getByText(/over the 60 MB limit/)).toBeVisible();
    expect(within(rowOf('credit-post')).getByText('DRAFTED')).toBeVisible();
  });

  it('shows why when the picked folder is not an Import bundle', async () => {
    renderPage();
    const user = userEvent.setup();

    await user.upload(screen.getByLabelText('Import bundle folder'), [picked('other/readme.txt', 'x')]);

    expect(await screen.findByText(/has no bundle.json/)).toBeVisible();
    expect(screen.getByRole('button', { name: 'Dry run' })).toBeDisabled();
  });

  it('shows a warning instead of the picker when the member may not publish posts', () => {
    useAuthStore.setState({ user: { ...admin, perms: ['POST_WRITE'] } });
    renderPage();

    expect(screen.getByText('You may not import posts.')).toBeVisible();
    expect(screen.queryByLabelText('Import bundle folder')).not.toBeInTheDocument();
  });
});
