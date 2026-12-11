import type { components, operations } from '../../../shared/types/api';

/** A Redirect as Administrators see it (`searchRedirects`); `lastHitAt` is null until the first `301`. */
export type Redirect = components['schemas']['RedirectView'];
export type RedirectPage = components['schemas']['RedirectPage'];
export type CreateRedirectRequest = components['schemas']['CreateRedirectRequest'];
export type UpdateRedirectRequest = components['schemas']['UpdateRedirectRequest'];
export type ChangePostSlugRequest = components['schemas']['ChangePostSlugRequest'];
export type RedirectQuery = NonNullable<operations['searchRedirects']['parameters']['query']>;
