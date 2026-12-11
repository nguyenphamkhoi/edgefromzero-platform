import type { components } from '../../../shared/types/api';

/** FRM-08: the moderation requests (`setThreadPin`, `setThreadLock`, `moveThread`, `hideThread`, `hideReply`). */
export type PinThreadRequest = components['schemas']['PinThreadRequest'];
export type PinScope = PinThreadRequest['scope'];
export type LockThreadRequest = components['schemas']['LockThreadRequest'];
export type MoveThreadRequest = components['schemas']['MoveThreadRequest'];
export type HideRequest = components['schemas']['HideRequest'];
