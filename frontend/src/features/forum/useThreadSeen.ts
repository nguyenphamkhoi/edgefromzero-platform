import { useEffect } from 'react';
import { useMarkThreadSeen } from './api';
import { SEEN_INTERVAL_MS } from './readTracking';

/**
 * FRM-15: the "seen" ping of a thread page. Once `target` (the end of the page's last reply) has been on screen and the
 * tab is visible, it sends `lastReadNumber` (the highest reply number of the shown page, 0 for the first post only),
 * then again every 60 seconds while the tab stays visible; a hidden tab sends nothing until it is visible again. Pass
 * `null` for a guest or while the page is not shown. Without `IntersectionObserver` nothing is sent.
 */
export function useThreadSeen(threadNumber: number, lastReadNumber: number | null, target: Element | null) {
  const { mutate } = useMarkThreadSeen(threadNumber);

  useEffect(() => {
    if (lastReadNumber === null || !target || typeof IntersectionObserver === 'undefined') return;
    let reached = false;
    let pinged = false;
    let timer: ReturnType<typeof setInterval> | undefined;
    const ping = () => mutate({ lastReadNumber });
    const stop = () => {
      clearInterval(timer);
      timer = undefined;
    };
    const start = () => {
      if (!reached || document.visibilityState !== 'visible' || timer !== undefined) return;
      if (!pinged) {
        pinged = true;
        ping();
      }
      timer = setInterval(ping, SEEN_INTERVAL_MS);
    };
    const observer = new IntersectionObserver((entries) => {
      if (!entries.some((entry) => entry.isIntersecting)) return;
      reached = true;
      observer.disconnect();
      start();
    });
    const onVisibility = () => (document.visibilityState === 'visible' ? start() : stop());
    observer.observe(target);
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      observer.disconnect();
      stop();
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [lastReadNumber, target, mutate]);
}
