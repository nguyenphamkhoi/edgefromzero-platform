import type { components, operations } from '../../shared/types/api';

type Schemas = components['schemas'];

export type Notification = Schemas['NotificationView'];
export type NotificationPage = Schemas['NotificationPage'];
export type UnreadCount = Schemas['UnreadCount'];
export type MarkedCount = Schemas['MarkedCount'];

export type NotificationQuery = NonNullable<operations['listMyNotifications']['parameters']['query']>;
