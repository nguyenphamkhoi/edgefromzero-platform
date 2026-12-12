import { z } from 'zod';

/** The server's limit (JRN-03 §3): the file is refused above 5 MB. */
export const MAX_FILE_BYTES = 5 * 1024 * 1024;

/** The import dialog's one field: the report file, required, not empty and at most 5 MB. */
export const importFileSchema = z.object({
  file: z
    .custom<File | null>((value) => value === null || value instanceof File)
    .transform((file, context) => {
      if (!(file instanceof File)) {
        context.addIssue({ code: 'custom', message: 'Choose the report file.' });
        return z.NEVER;
      }
      if (file.size === 0) {
        context.addIssue({ code: 'custom', message: 'The file is empty.' });
        return z.NEVER;
      }
      if (file.size > MAX_FILE_BYTES) {
        context.addIssue({ code: 'custom', message: 'The file is larger than 5 MB; import it in parts.' });
        return z.NEVER;
      }
      return file;
    }),
});

export type ImportFileValues = z.input<typeof importFileSchema>;
export type ImportFileData = z.output<typeof importFileSchema>;
