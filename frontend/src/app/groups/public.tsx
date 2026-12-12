import { GotchasPage } from '../../features/blog/pages/GotchasPage';
import { HomePage } from '../../features/blog/pages/HomePage';
import { NotFoundPage } from '../../features/blog/pages/NotFoundPage';
import { PostListPage } from '../../features/blog/pages/PostListPage';
import { PostPage } from '../../features/blog/pages/PostPage';
import { SeriesPage } from '../../features/blog/pages/SeriesPage';
import { SitePage } from '../../features/blog/pages/SitePage';
import { TopicPage } from '../../features/blog/pages/TopicPage';
import type { SitePageSlug } from '../../features/blog/types';
import { CategoryPage } from '../../features/forum/pages/CategoryPage';
import { ForumHomePage } from '../../features/forum/pages/ForumHomePage';
import { TagThreadsPage } from '../../features/forum/pages/TagThreadsPage';
import { ThreadPage } from '../../features/forum/pages/ThreadPage';
import { UnsubscribePage } from '../../features/notifications/pages/UnsubscribePage';
import { SubscribeConfirmPage } from '../../features/newsletter/pages/SubscribeConfirmPage';
import { SubscribePage } from '../../features/newsletter/pages/SubscribePage';
import { PreviewPage } from '../../features/preview/pages/PreviewPage';
import { MemberPage } from '../../features/profile/pages/MemberPage';
import { SearchPage } from '../../features/search/pages/SearchPage';

type PublicPage =
  | {
      page:
        | 'home'
        | 'posts'
        | 'post'
        | 'series'
        | 'member'
        | 'forum'
        | 'forumCategory'
        | 'forumTag'
        | 'forumThread'
        | 'unsubscribe'
        | 'subscribe'
        | 'subscribeConfirm'
        | 'topic'
        | 'gotchas'
        | 'search'
        | 'preview'
        | 'notFound';
    }
  | { page: 'sitePage'; slug: SitePageSlug };

// Route group `public`: blog, series and forum reading pages join here. Never import admin or journal code.
export default function PublicGroup(props: PublicPage) {
  switch (props.page) {
    case 'home':
      return <HomePage />;
    case 'posts':
      return <PostListPage />;
    case 'post':
      return <PostPage />;
    case 'series':
      return <SeriesPage />;
    case 'member':
      return <MemberPage />;
    case 'forum':
      return <ForumHomePage />;
    case 'sitePage':
      return <SitePage slug={props.slug} />;
    case 'forumCategory':
      return <CategoryPage />;
    case 'forumTag':
      return <TagThreadsPage />;
    case 'forumThread':
      return <ThreadPage />;
    case 'unsubscribe':
      return <UnsubscribePage />;
    case 'subscribe':
      return <SubscribePage />;
    case 'subscribeConfirm':
      return <SubscribeConfirmPage />;
    case 'topic':
      return <TopicPage />;
    case 'gotchas':
      return <GotchasPage />;
    case 'search':
      return <SearchPage />;
    case 'preview':
      return <PreviewPage />;
    case 'notFound':
      return <NotFoundPage />;
  }
}
