import type { components, operations } from '../../../shared/types/api';

export type DeliveryPage = components['schemas']['DeliveryPage'];
export type Delivery = components['schemas']['DeliveryView'];
export type DeliveryQuery = NonNullable<operations['listFailedDeliveries']['parameters']['query']>;
/** The statuses the list may be filtered by (the server refuses `SENT`). */
export type DeliveryListStatus = Exclude<Delivery['status'], 'SENT'>;

export type DeadLetterPage = components['schemas']['DeadLetterListResponse'];
export type DeadLetter = components['schemas']['DeadLetterView'];
export type DeadLetterDetail = components['schemas']['DeadLetterDetailView'];
export type DeadLetterQuery = NonNullable<operations['listDeadLetters']['parameters']['query']>;
export type DeadLetterStatus = DeadLetter['status'];

/** The six modules that hold Dead letters (the server answers 400 for any other). */
export const DEAD_LETTER_MODULES = ['identity', 'content', 'forum', 'journal', 'notification', 'admin'] as const;
export type DeadLetterModule = (typeof DEAD_LETTER_MODULES)[number];
