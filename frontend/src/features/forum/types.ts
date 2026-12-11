import type { components, operations } from '../../shared/types/api';

/** A Category on the public `/forum` list (`listPublicCategories`); `latest` is null while it has no visible thread. */
export type ForumCategory = components['schemas']['CategoryView'];
export type LatestThread = components['schemas']['LatestThread'];

/** A thread page (`getThread`); `slug` is the canonical one, `version` goes back with an edit. */
export type ThreadView = components['schemas']['ThreadView'];
export type ThreadListItem = components['schemas']['ThreadListItem'];
export type ThreadPage = components['schemas']['ThreadPage'];
export type ThreadAuthor = components['schemas']['ThreadAuthor'];
export type StartedThread = components['schemas']['StartedThread'];
export type StartThreadRequest = components['schemas']['StartThreadRequest'];
export type EditThreadRequest = components['schemas']['EditThreadRequest'];
/** The Accepted answer shown under the first post (FRM-07); null on `ThreadView` while none is set. */
export type AcceptedAnswerView = components['schemas']['AcceptedAnswerView'];
export type AcceptAnswerRequest = components['schemas']['AcceptAnswerRequest'];

/** A Tag on the public list (`listTags`), by name; `threadCount` counts visible threads (FRM-02). */
export type ForumTag = components['schemas']['TagView'];
/** A Tag as a thread carries it (FRM-02): a chip that links to `/forum/tag/<slug>`. */
export type ThreadTag = components['schemas']['ThreadTag'];
export type TagNameRequest = components['schemas']['TagNameRequest'];

/** A reply (`listReplies`, `postReply`, `editReply`); a deleted one has no body, author or edited marker. */
export type ReplyView = components['schemas']['ReplyView'];
export type ReplyPage = components['schemas']['ReplyPage'];
export type PostReplyRequest = components['schemas']['PostReplyRequest'];
export type EditReplyRequest = components['schemas']['EditReplyRequest'];

/** FRM-15, for a signed-in caller only: a list row's read position and a thread's first Unread Reply (`page` from 0). */
export type ReadState = components['schemas']['ReadState'];
export type FirstUnread = components['schemas']['FirstUnread'];
export type MarkThreadSeenRequest = components['schemas']['MarkThreadSeenRequest'];
/** An earlier version of a first post or a reply (`listThreadRevisions`, `listReplyRevisions`), newest first (FRM-09). */
export type ForumRevisionView = components['schemas']['ForumRevisionView'];
export type ForumRevisionPage = components['schemas']['ForumRevisionPage'];

/** The list tabs (`listThreads`); `top` comes with FRM-06. */
export type ThreadSort = NonNullable<NonNullable<operations['listThreads']['parameters']['query']>['sort']>;

/** The period of the `top` tab (FRM-06); the server's default is `week`. */
export type ThreadPeriod = NonNullable<NonNullable<operations['listThreads']['parameters']['query']>['period']>;

/** A post's Reactions (FRM-06): every kind's count and the caller's kinds (empty for guests). */
export type Reactions = components['schemas']['ReactionsView'];
export type ReactionKind = components['schemas']['ToggleReactionRequest']['kind'];

/** Threads per page of a Category (FRM-03 §6). */
export const THREADS_PAGE_SIZE = 20;

/** Replies per page of a thread (FRM-04 §6). */
export const REPLIES_PAGE_SIZE = 20;

/** How long the author may edit a thread after posting it (Phase 2 decision 36). */
export const EDIT_WINDOW_MS = 24 * 60 * 60 * 1000;

/** A Member's effective Watch level of a thread or category (FRM-10); `inherited` when no row of their own sets it. */
export type SubscriptionView = components['schemas']['SubscriptionView'];
export type WatchLevel = SubscriptionView['level'];
/** The account's forum settings (`getMyForumSettings`): Auto-watch, on by default. */
export type ForumSettings = components['schemas']['ForumSettingsView'];

/** At most this many Tags on a thread (FRM-02 §3). */
export const MAX_THREAD_TAGS = 3;
/** Earlier versions per page of an edit history (FRM-09 §2: default 20). */
export const REVISIONS_PAGE_SIZE = 20;
/** An image uploaded for a forum post (`uploadForumImage`, FRM-14): `url` is its public `/media/forum/…` address. */
export type ForumImageView = components['schemas']['ForumImageView'];
