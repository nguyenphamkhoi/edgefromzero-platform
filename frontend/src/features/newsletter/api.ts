import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from '../../shared/api/client';
import type { NewsletterConfirmation, NewsletterSetting, SubscriptionRequest } from './types';

const PUBLIC = '/api/v1/public/newsletter';
const MINE = '/api/v1/me/newsletter';

export const newsletterKeys = {
  all: ['newsletter'] as const,
  mine: () => [...newsletterKeys.all, 'mine'] as const,
};

/**
 * `POST /api/v1/public/newsletter/subscriptions`: answers `202 {}` for every address, known or not (NTF-06); errors
 * are `400 VALIDATION_FAILED`, `400 CAPTCHA_FAILED` and `429 RATE_LIMITED` (3 an hour per client IP).
 */
export function useRequestNewsletterSubscription() {
  return useMutation({
    mutationFn: async (body: SubscriptionRequest): Promise<void> => {
      await apiClient.post(`${PUBLIC}/subscriptions`, body);
    },
  });
}

/** `POST /api/v1/public/newsletter/confirmation` with the token from the link's fragment; `400 NEWSLETTER_TOKEN_INVALID`. */
export function useConfirmNewsletterSubscription() {
  return useMutation({
    mutationFn: async (token: string): Promise<NewsletterConfirmation> =>
      (await apiClient.post<NewsletterConfirmation>(`${PUBLIC}/confirmation`, { token })).data,
  });
}

/** `GET /api/v1/me/newsletter`: whether the signed-in member gets the newsletter. */
export function useMyNewsletterSubscription() {
  return useQuery({
    queryKey: newsletterKeys.mine(),
    queryFn: async (): Promise<NewsletterSetting> => (await apiClient.get<NewsletterSetting>(MINE)).data,
  });
}

/** `PUT /api/v1/me/newsletter`: one click on or off; `409 NEWSLETTER_EMAIL_UNVERIFIED` without a verified address. */
export function useSetMyNewsletterSubscription() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (subscribed: boolean): Promise<NewsletterSetting> =>
      (await apiClient.put<NewsletterSetting>(MINE, { subscribed })).data,
    onSuccess: (setting) => queryClient.setQueryData(newsletterKeys.mine(), setting),
    onSettled: () => queryClient.invalidateQueries({ queryKey: newsletterKeys.mine() }),
  });
}
