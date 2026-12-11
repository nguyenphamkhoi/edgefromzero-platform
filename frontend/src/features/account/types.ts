import type { components } from '../../shared/types/api';

type Schemas = components['schemas'];

export type MySession = Schemas['MySession'];

export type LinkedLogin = Schemas['LinkedLoginResponse'];

export type ChangePasswordRequest = Schemas['ChangePasswordRequest'];
export type EmailChangeRequest = Schemas['EmailChangeRequest'];

export type DeletionRequest = Schemas['DeletionRequest'];
export type DeletionScheduled = Schemas['DeletionScheduledResponse'];
