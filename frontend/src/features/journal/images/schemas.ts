import { z } from 'zod';
import { STAGES, type ImageStage } from './types';

/** The limits equal the API's (JRN-06 §3, decision 19). */
export const LIMITS = { captionMax: 200, perTrade: 20, fileMaxBytes: 10 * 1024 * 1024 } as const;

/** A TradingView snapshot link, the same pattern the server checks. */
export const TRADINGVIEW_LINK = /^https:\/\/(www\.)?tradingview\.com\/x\/[A-Za-z0-9]+\/?$/;

const stage = z.enum(STAGES as [ImageStage, ...ImageStage[]]);
const caption = z.string().trim().max(LIMITS.captionMax, `Use at most ${LIMITS.captionMax} characters.`);

/** Stage and caption, for a new file and for an edit. */
export const imageDetailsSchema = z.object({ stage, caption });

export const imageLinkSchema = z.object({
  url: z
    .string()
    .trim()
    .regex(TRADINGVIEW_LINK, 'Paste a TradingView snapshot link, such as https://www.tradingview.com/x/AbC123/.'),
  stage,
  caption,
});

export type ImageDetailsValues = z.input<typeof imageDetailsSchema>;
export type ImageDetailsData = z.output<typeof imageDetailsSchema>;
export type ImageLinkValues = z.input<typeof imageLinkSchema>;
export type ImageLinkData = z.output<typeof imageLinkSchema>;

/** An empty caption is sent as none. */
export const captionOrNull = (value: string): string | null => (value === '' ? null : value);
