import type { components } from '../../shared/types/api';

type Schemas = components['schemas'];

// The generated types mark every field optional (the OpenAPI document has no `required` lists yet). The server always
// sends these fields; only the ones named in the second type can be empty (null or absent).
type Always<T, Empty extends keyof T> = Required<Omit<T, Empty>> & Pick<T, Empty>;

export type ProfileView = Always<Schemas['ProfileView'], 'bio' | 'websiteUrl' | 'avatarUrl' | 'handleChangeableAt'>;
export type SanctionView = Always<Schemas['SanctionView'], 'until'>;
export type PublicProfile = Omit<
  Always<Schemas['PublicProfile'], 'bio' | 'websiteUrl' | 'avatarUrl' | 'sanctions'>,
  'sanctions'
> & {
  sanctions?: SanctionView[];
};
export type UpdateProfileRequest = Schemas['UpdateProfileRequest'];
export type AvatarResponse = Schemas['AvatarResponse'];
