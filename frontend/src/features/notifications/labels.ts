import type { NotificationChannel, NotificationPreferenceType } from './types';

/** What each notification type is about, as the preferences page names it. */
export const PREFERENCE_TYPE_LABELS: Record<NotificationPreferenceType, string> = {
  REPLY_IN_WATCHED: 'Replies in threads I watch',
  MENTION: 'Mentions of me',
  ANSWER_ACCEPTED: 'My answer is accepted',
  REPORT_OUTCOME: 'Outcome of my reports',
  MODERATION_QUEUE: 'New items in the moderation queue',
  NEW_POST: 'New blog posts',
  RULE_ALERT: 'Trading rule alerts',
  WEEKLY_REVIEW_DUE: 'Weekly review due',
};

export const CHANNEL_LABELS: Record<NotificationChannel, string> = {
  IN_APP: 'In the app',
  EMAIL: 'In the app and by email',
  DIGEST: 'In the app and in the digest',
  OFF: 'Off',
};
