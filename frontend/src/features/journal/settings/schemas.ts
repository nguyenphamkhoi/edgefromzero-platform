import { z } from 'zod';
import type { JournalSettings, SaveJournalSettingsRequest } from './types';

/** The limits equal the API's (JRN-05 §3): 0 turns a rule alert off. */
export const SETTINGS_LIMITS = { minutesMax: 1440, tradesMax: 100 } as const;

const whole = (max: number, message: string) =>
  z
    .string()
    .trim()
    .refine((value) => /^\d{1,4}$/.test(value) && Number(value) <= max, message);

export const settingsSchema = z.object({
  requirePlan: z.boolean(),
  minutesAfterLoss: whole(
    SETTINGS_LIMITS.minutesMax,
    `Enter whole minutes from 0 to ${SETTINGS_LIMITS.minutesMax} (0 turns the alert off).`,
  ),
  maxTradesPerDay: whole(
    SETTINGS_LIMITS.tradesMax,
    `Enter a number of trades from 0 to ${SETTINGS_LIMITS.tradesMax} (0 turns the alert off).`,
  ),
});

export type SettingsFormValues = z.input<typeof settingsSchema>;

export function toSettingsFormValues(settings: JournalSettings): SettingsFormValues {
  return {
    requirePlan: settings.requirePlan,
    minutesAfterLoss: String(settings.minutesAfterLoss),
    maxTradesPerDay: String(settings.maxTradesPerDay),
  };
}

export function toSettingsRequest(values: SettingsFormValues): SaveJournalSettingsRequest {
  return {
    requirePlan: values.requirePlan,
    minutesAfterLoss: Number(values.minutesAfterLoss.trim()),
    maxTradesPerDay: Number(values.maxTradesPerDay.trim()),
  };
}
