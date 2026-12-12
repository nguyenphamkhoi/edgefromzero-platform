import type { components } from '../types/api';

export type ErrorCodeValue = components['schemas']['ErrorCodeValue'];

/**
 * The one place that maps API error codes to English messages. Typed by the generated `ErrorCodeValue`, so a code the
 * server adds fails `typecheck` until it has a message here.
 */
const messages: Record<ErrorCodeValue, string> = {
  VALIDATION_FAILED: 'Please check the highlighted fields.',
  UNAUTHENTICATED: 'Please log in to continue.',
  REFRESH_TOKEN_INVALID: 'Your session has expired. Please log in again.',
  TOKEN_REUSED: 'Your session ended; log in again.',
  FORBIDDEN: 'You do not have permission to do that.',
  NOT_FOUND: 'We could not find what you asked for.',
  MALFORMED_REQUEST: 'We could not read that request. Please try again.',
  METHOD_NOT_ALLOWED: 'That action is not available.',
  UNSUPPORTED_MEDIA_TYPE: 'That kind of content is not supported.',
  CONFLICT: 'That conflicts with the current state. Please refresh and try again.',
  RATE_LIMITED: 'Too many requests. Please wait a moment and try again.',
  INTERNAL_ERROR: 'Something went wrong on our side. Please try again.',
  IMAGE_INVALID: 'That file is not a valid image.',
  IMAGE_TOO_LARGE: 'That image is too large (at most 10 MB).',
  QUOTA_EXCEEDED: 'You have used all your storage space.',
  STORAGE_KEY_INVALID: 'That file location is not valid.',
  HANDLE_INVALID: 'Use 3 to 20 lowercase letters, digits or underscores.',
  HANDLE_RESERVED: 'That handle is reserved. Please choose another.',
  HANDLE_TAKEN: 'That handle is already taken. Please choose another.',
  HANDLE_CHANGE_TOO_SOON: 'You changed your handle recently. You can change it again 30 days after the last change.',
  PASSWORD_TOO_WEAK: 'That password is too common or too weak. Please choose another.',
  INVALID_CREDENTIALS: 'The email or password is not correct.',
  MFA_CODE_INVALID: 'That code is not valid. Check the code in your authenticator app and try again.',
  MFA_TICKET_INVALID: 'Your login step has expired. Please log in again.',
  MFA_REQUIRED: 'Set up two-factor authentication to continue.',
  TOTP_ALREADY_ENABLED: 'Two-factor authentication is already on.',
  TOTP_NOT_PENDING: 'Start the setup again to get a new secret.',
  TOTP_NOT_ENABLED: 'Two-factor authentication is not on.',
  TOTP_REQUIRED_FOR_STAFF: 'Two-factor authentication is required for staff accounts and cannot be turned off.',
  TOKEN_INVALID: 'This link is invalid or expired.',
  CURRENT_PASSWORD_INVALID: 'The current password is not correct.',
  PASSWORD_NOT_SET: 'Your account has no password yet. Use "Forgot password" to set one.',
  EMAIL_UNCHANGED: 'That is already your email address.',
  EMAIL_TAKEN: 'That email address is already in use.',
  PASSWORD_REQUIRED: 'Set a password first, so you can still log in after unlinking.',
  ALREADY_BANNED: 'This account is already banned.',
  ALREADY_MUTED: 'This account is already muted.',
  ALREADY_VERIFIED: 'This email address is already verified.',
  LAST_ADMINISTRATOR: 'This would leave no Administrator. Give the role to another member first.',
  SANCTION_TARGET_PROTECTED: 'You cannot ban or mute this account.',
  EXPORT_TOO_LARGE:
    'More than 20,000 trades match this filter. Narrow the filter (dates, account or status) and export again.',
  EXPORT_TOO_SOON: 'You can request one data export every 24 hours. Please try again later.',
  RECENT_LOGIN_REQUIRED: 'Log out, log in again with Google or GitHub, then try again within 10 minutes.',
  TEMPLATE_INVALID: 'That template is not valid. Check its placeholders and try again.',
  TEMPLATE_VERSION_CONFLICT:
    'Someone saved this template after you opened it. Load the latest version, then make your changes again.',
  SLUG_TAKEN: 'Another post took this address at the same moment. Save again to get a new one.',
  POST_VERSION_CONFLICT:
    'Someone saved this post after you opened it. Load the latest version, then make your changes again.',
  POST_TRANSITION_INVALID: 'This post has moved on since you opened it. Reload the page to see its current status.',
  PAGE_VERSION_CONFLICT:
    'Someone saved this page after you opened it. Load the latest version, then make your changes again.',
  POST_NOT_EDITABLE: 'A post in review or scheduled cannot be edited. Ask an administrator to send it back first.',
  POST_IMAGE_ALT_MISSING: 'Every image in the post needs alt text first. Select an image and press Alt to add it.',
  SERIES_SLUG_TAKEN: 'Another series already uses this slug. Choose another, or leave it empty to use the title.',
  SERIES_NOT_EMPTY: 'This series still has lessons. Remove them before deleting the series.',
  POST_IN_OTHER_SERIES: 'This post became a lesson of another series at the same moment. Reload and try again.',
  PREVIEW_NOT_FOUND: 'This preview link is not valid. It may have expired or been replaced by a newer link.',
  CATEGORY_NOT_FOUND: 'That forum category no longer exists.',
  CATEGORY_SLUG_TAKEN: 'Another category already uses this slug. Choose another.',
  CATEGORY_SYSTEM_PROTECTED:
    'This is a system category: it cannot be deleted, and who may start threads and its Q&A mode stay as they are.',
  REGISTRATION_CLOSED: 'Registration is closed at the moment. Members who already have an account can still log in.',
  SETTING_INVALID: 'One of the settings is not valid. Check the highlighted field.',
  DEAD_LETTER_STATE_INVALID: 'This dead letter changed in the meantime. Reload the list and try again.',
  DEAD_LETTER_NOT_REDRIVABLE:
    'This dead letter belongs to a sensitive event and cannot be re-driven. You can discard it.',
  DELIVERY_STATE_INVALID: 'Only a failed email can be retried or discarded. Reload the list and try again.',
  CATEGORY_NOT_EMPTY: 'This category still holds threads, so it cannot be deleted.',
  CATEGORY_STAFF_ONLY: 'Only staff can start threads in this category.',
  THREAD_NOT_FOUND: 'That thread does not exist or is no longer available.',
  MEMBER_MUTED: 'You are muted for now, so you cannot write in the forum.',
  EDIT_WINDOW_CLOSED: 'A post can be edited only within 24 hours of posting it.',
  CHANNEL_NOT_ALLOWED: 'This notification type does not offer that channel.',
  TAG_NOT_FOUND: 'That tag does not exist or was deleted.',
  TAG_SLUG_TAKEN: 'Another tag already has this name. Choose another.',
  CAPTCHA_FAILED: 'The check that you are not a robot failed. Please try again.',
  NEWSLETTER_TOKEN_INVALID: 'This link has expired or was already used.',
  NEWSLETTER_EMAIL_UNVERIFIED: 'Verify your email address before you subscribe to the newsletter.',
  NEWSLETTER_IMPORT_INVALID: 'This file is not a Kit subscriber export we can read.',
  NEWSLETTER_IMPORT_TOO_LARGE: 'The export has more than 50 000 rows. Split it and import it in parts.',
  REPLY_NOT_FOUND: 'That reply does not exist or is no longer available.',
  THREAD_LOCKED: 'This thread is locked, so it takes no new replies.',
  NOT_A_QA_CATEGORY: 'Answers can be accepted in question-and-answer categories only.',
  ALREADY_HIDDEN: 'This is already hidden. Reload the page to see its current state.',
  NOT_HIDDEN: 'This is not hidden, so there is nothing to restore. Reload the page to see its current state.',
  SAME_CATEGORY: 'The thread is already in this category. Choose another one.',
  SYSTEM_CATEGORY_PROTECTED:
    'Threads cannot be moved into a system category, and a blog discussion stays in its system category.',
  SLUG_NOT_FROZEN: 'This post was never published, so its address still follows its title. Change the title instead.',
  REDIRECT_LOOP: 'This would send the address back to itself. Delete the redirect to this post first.',
  REDIRECT_EXISTS: 'A redirect from this address already exists. Delete it first.',
  REDIRECT_FROM_IN_USE: 'A post uses this address now, so it cannot redirect elsewhere.',
  POST_NOT_PUBLISHED: 'Only a published post can start a newsletter issue.',
  ISSUE_NOT_EDITABLE: 'Only a draft issue can be edited. Reload the page to see its current status.',
  ISSUE_NOT_SENDABLE: 'Only a draft issue can be sent. Reload the page to see its current status.',
  ISSUE_SEND_IN_PROGRESS: 'Another issue is being sent. Wait until it has finished, then try again.',
  NO_RECIPIENTS: 'No subscriber has confirmed yet, so there is nobody to send the issue to.',
  EMAIL_NOT_AVAILABLE: 'Your account has no verified email address to send the test to.',
  OWN_POST_REACTION: 'You cannot react to your own post.',
  TRADING_ACCOUNT_NOT_FOUND: 'That trading account does not exist or was deleted.',
  ACCOUNT_NAME_TAKEN: 'Another of your accounts already has this name. Choose another.',
  ACCOUNT_IN_USE: 'Trades use this account, so it cannot be deleted. Archive it instead.',
  INSTRUMENT_NOT_FOUND: 'That instrument does not exist or was deleted.',
  INSTRUMENT_SYMBOL_TAKEN: 'Another of your instruments already has this symbol. Choose another.',
  INSTRUMENT_IN_USE: 'Trades use this instrument, so it cannot be deleted.',
  SETUP_NOT_FOUND: 'That setup does not exist or was deleted.',
  SETUP_NAME_TAKEN: 'You already have a setup with this name. Choose another name.',
  SETUP_IN_USE: 'A trade uses this setup, so it cannot be deleted. Retire it instead.',
  TRADE_NOT_FOUND: 'That trade does not exist or was deleted.',
  TRADE_EXITS_INVALID:
    'The exits do not fit the trade: their sizes may not add up to more than its size, each needs a size above 0, and none can be before the entry.',
  TRADE_TRANSITION_INVALID: 'The trade is no longer in a stage that allows this. Reload it to see its current status.',
  ACCOUNT_ARCHIVED: 'This account is archived. Restore it on the Accounts page to add trades to it.',
  SETUP_RETIRED: 'This setup is retired. Make it active again on the Setups page, or choose another.',
  IMPORT_FILE_TOO_LARGE: 'The report is too large to import at once. Export a shorter period and import it in parts.',
  IMPORT_FORMAT_UNKNOWN: 'This file is not an MT5 history report (HTML) or a CSV we can read.',
  IMPORT_LAYOUT_UNKNOWN: 'The report is missing a column we need. Export the history report in English and try again.',
  IMPORT_ACCOUNT_MISMATCH: 'This report is of another MT5 login than the one imported into this account before.',
  IMPORT_NOT_FOUND: 'That import does not exist or was deleted.',
  IMPORT_ALREADY_UNDONE: 'This import was already undone.',
  TRADE_PLAN_REQUIRED:
    'Your settings require a complete plan (thesis, invalidation and confidence) before a trade opens. Write the plan first.',
  IMAGE_NOT_FOUND: 'That screenshot does not exist or was deleted.',
  TRADINGVIEW_LINK_INVALID: 'Paste a TradingView snapshot link, such as https://www.tradingview.com/x/AbC123/.',
  TRADE_IMAGE_LIMIT: 'A trade holds at most 20 screenshots. Delete one to add another.',
  CHART_READER_UNAVAILABLE: 'The chart reader is not available on this server. Enter the values by hand.',
  IMAGE_NOT_READABLE: 'A TradingView link cannot be read. Upload or paste the screenshot itself to read it.',
  CHART_READER_BUSY: 'The chart reader is busy with another image. Try again in a few seconds.',
  MISTAKE_NOT_FOUND: 'That mistake does not exist. Reload the page to see your current list.',
  MISTAKE_NAME_TAKEN: 'You already have a mistake with this name. Choose another name.',
  MISTAKE_MERGED: 'This mistake was merged into another one, so it stays retired.',
  MISTAKE_MERGE_INVALID: 'Merge needs two different mistakes that are both active.',
  MISTAKE_RETIRED: 'A retired mistake cannot be added to a trade. Make it active again on the Mistakes page.',
  MISTAKE_LIMIT_REACHED: 'You keep the most mistakes allowed (200). Merge or rename one instead.',
  TRADE_NOT_CLOSED: 'Only a closed trade can be reviewed or shared. Enter its exits first.',
  LESSON_POST_NOT_FOUND: 'That post is not published. Choose another lesson post or remove the link.',
  ANALYTICS_TOO_MANY_TRADES: 'The filter matches more than 20,000 closed trades. Narrow it down by dates or account.',
  TRADE_ALREADY_SHARED: 'This trade is already shared. Unshare it on the Shared trades page to share it again.',
  SHARE_NOT_FOUND: 'That shared trade does not exist. Reload the page to see your current list.',
  SHARE_ALREADY_UNSHARED: 'This trade is already unshared.',
  WEEKLY_REVIEW_NOT_FOUND: 'That weekly review does not exist. Pick a week from your list.',
  WEEKLY_REVIEW_EXISTS: 'You already have a review of this week. Open it from your list.',
  WEEKLY_REVIEW_COMPLETED: 'This weekly review is completed and keeps its figures. Reopen it to recompute.',
  REPORT_ALREADY_OPEN: 'You already reported this. A Moderator will look at it.',
  REPORT_OWN_TARGET: 'You cannot report your own content or yourself.',
  REPORTS_ALREADY_DECIDED: 'Another Moderator already decided these reports. Reload the queue.',
  DECISION_NOT_ALLOWED: 'This decision does not fit this report. Choose another one.',
  AUTHOR_NOT_MUTED: 'Mute the author first, then decide the reports.',
  LINK_LIMIT_EXCEEDED: 'This post has more links than your trust level allows. Remove some links and try again.',
  IMAGES_NOT_ALLOWED: 'Images can be added once your trust level is 1 or higher; use only images you uploaded.',
  VIDEO_NOT_ALLOWED: 'Videos can be added once your trust level is 2 or higher.',
  NOT_PENDING: 'This post no longer waits for approval. Refresh the queue.',
};

/** Codes that come from somewhere other than a problem document (`OAUTH_FAILED` from the `?error=` redirect). */
const otherMessages: Record<string, string> = {
  OAUTH_FAILED: 'We could not sign you in with that provider. Try again or use another way to log in.',
  TOO_MANY_REQUESTS: 'Too many attempts. Please wait a moment and try again.',
};

function isErrorCode(code: string): code is ErrorCodeValue {
  return Object.hasOwn(messages, code);
}

export const GENERIC_ERROR_MESSAGE = 'Something went wrong. Please try again.';

/** MIG-05 (decision 21): a `502`, `503` or `504` from the proxy while the app restarts (a deploy) or is down. */
export const UPDATING_MESSAGE = 'The site is being updated, try again in a minute.';

/** `retryAfterSeconds` (the `Retry-After` of a 429) makes the rate-limit message name the wait. */
export function errorMessage(code: string | undefined, retryAfterSeconds?: number): string {
  if (code === 'RATE_LIMITED' && retryAfterSeconds) {
    const minutes = Math.ceil(retryAfterSeconds / 60);
    const wait =
      retryAfterSeconds < 60 ? `${retryAfterSeconds} seconds` : `${minutes} minute${minutes === 1 ? '' : 's'}`;
    return `Too many attempts. Please wait ${wait} and try again.`;
  }
  if (!code) return GENERIC_ERROR_MESSAGE;
  if (isErrorCode(code)) return messages[code];
  return (Object.hasOwn(otherMessages, code) ? otherMessages[code] : undefined) ?? GENERIC_ERROR_MESSAGE;
}
