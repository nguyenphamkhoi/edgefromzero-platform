import { importFileSchema, MAX_FILE_BYTES } from './schemas';

function file(size: number): File {
  return new File([new Uint8Array(size)], 'report.html', { type: 'text/html' });
}

describe('importFileSchema', () => {
  it('accepts a file when it is not empty and at most 5 MB', () => {
    expect(importFileSchema.safeParse({ file: file(10) }).success).toBe(true);
  });

  it('refuses when no file is chosen, it is empty or larger than 5 MB', () => {
    const messages = [null, file(0), file(MAX_FILE_BYTES + 1)].map((value) => {
      const result = importFileSchema.safeParse({ file: value });
      return result.success ? '' : result.error.issues[0]?.message;
    });
    expect(messages).toEqual([
      'Choose the report file.',
      'The file is empty.',
      'The file is larger than 5 MB; import it in parts.',
    ]);
  });
});
