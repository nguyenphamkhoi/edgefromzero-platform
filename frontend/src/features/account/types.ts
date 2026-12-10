import type { components } from '../../shared/types/api';

type Schemas = components['schemas'];

// The generated types mark every field optional (the OpenAPI document has no `required` lists yet). The server always
// sends these fields; only `ip` can be empty (null or absent).
type Always<T, Empty extends keyof T> = Required<Omit<T, Empty>> & Pick<T, Empty>;

export type MySession = Always<Schemas['MySession'], 'ip'>;

export type LinkedLogin = Required<Schemas['LinkedLoginResponse']>;

export type ChangePasswordRequest = Schemas['ChangePasswordRequest'];
export type EmailChangeRequest = Schemas['EmailChangeRequest'];

export type DeletionRequest = Schemas['DeletionRequest'];
export type DeletionScheduled = Required<Schemas['DeletionScheduledResponse']>;
