import { useAuthStore } from '../../shared/auth/authStore';
import { usePostReadingProgress, useSetPostRead } from './api';

export interface ReadingProgressState {
  /** False for a guest: no request is made and nothing is shown. */
  signedIn: boolean;
  /** Whether the signed-in Member has read the Post (the pending choice while a change is on its way). */
  read: boolean;
  /** True until the Member's state of this Post is known. */
  loading: boolean;
  /** True while a mark or unmark is on its way. */
  saving: boolean;
  setRead: (read: boolean) => void;
}

/**
 * The signed-in Member's Reading progress of one Post (CMS-14): whether it is read, and a setter that marks it read
 * (`PUT`) or unread (`DELETE`). For a guest it asks nothing and `setRead` does nothing.
 */
export function useReadingProgress(postId: string): ReadingProgressState {
  const signedIn = useAuthStore((s) => s.user !== null);
  const progress = usePostReadingProgress(postId, signedIn);
  const mutation = useSetPostRead();
  const stored = (progress.data?.total ?? 0) > 0;
  return {
    signedIn,
    read: signedIn && (mutation.isPending && mutation.variables ? mutation.variables.read : stored),
    loading: signedIn && progress.isPending,
    saving: mutation.isPending,
    setRead: (next: boolean) => {
      if (signedIn) mutation.mutate({ postId, read: next });
    },
  };
}
