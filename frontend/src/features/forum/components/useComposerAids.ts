import { useAuthStore } from '../../../shared/auth/authStore';
import type { ImageUploader } from '../../../shared/richtext/editor/RichTextEditor';
import { useMyProfile } from '../../profile/api';
import { mayUploadImages, showsLinkHint } from '../antiSpam';
import { useUploadForumImage } from '../api';

/**
 * FRM-14: what the composer offers by the signed-in Member's trust level (read from their profile): the image upload
 * from level 1 (and for holders of `FORUM_MODERATE`), the remaining-links hint at level 0. The server checks again.
 */
export function useComposerAids(): { uploadImage: ImageUploader | undefined; linkHint: boolean } {
  const user = useAuthStore((s) => s.user);
  const trustLevel = useMyProfile().data?.trustLevel;
  const upload = useUploadForumImage();
  const level = typeof trustLevel === 'number' ? trustLevel : undefined;
  return {
    uploadImage: mayUploadImages(user, level)
      ? (file, onProgress) => upload.mutateAsync({ file, onProgress })
      : undefined,
    linkHint: showsLinkHint(user, level),
  };
}
