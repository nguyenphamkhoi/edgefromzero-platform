/** `positive` above zero, `negative` below, `zero` otherwise (a decimal string from the API). */
export function sign(value: string): 'positive' | 'negative' | 'zero' {
  if (value.trim().startsWith('-') && /[1-9]/.test(value)) return 'negative';
  return /[1-9]/.test(value) ? 'positive' : 'zero';
}

/** `3725` seconds → `1 h 2 min`; under a minute → `under a minute`. */
export function formatDuration(seconds: number): string {
  const days = Math.floor(seconds / 86400);
  const hours = Math.floor((seconds % 86400) / 3600);
  const minutes = Math.floor((seconds % 3600) / 60);
  const parts = [days ? `${days} d` : '', hours ? `${hours} h` : '', minutes ? `${minutes} min` : ''].filter(Boolean);
  return parts.length ? parts.join(' ') : 'under a minute';
}
