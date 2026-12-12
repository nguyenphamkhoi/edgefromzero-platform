import type { RefObject } from 'react';

/**
 * FRM-14 (ADR 0012): the honeypot. People never see or reach this field (off screen, `aria-hidden`, out of the tab
 * order); a bot that fills it gets a plausible answer and nothing is stored.
 */
export function Honeypot({ id, inputRef }: { id: string; inputRef: RefObject<HTMLInputElement> }) {
  return (
    <div
      aria-hidden="true"
      style={{ position: 'absolute', left: -10000, top: 'auto', width: 1, height: 1, overflow: 'hidden' }}
    >
      <label htmlFor={id}>Website</label>
      <input id={id} ref={inputRef} type="text" name="website" tabIndex={-1} autoComplete="off" defaultValue="" />
    </div>
  );
}
