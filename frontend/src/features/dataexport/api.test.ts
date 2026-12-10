import { decodeProblem } from './api';

function bytes(text: string): ArrayBuffer {
  return new TextEncoder().encode(text).buffer as ArrayBuffer;
}

describe('decodeProblem', () => {
  it('parses the JSON problem of a failed download so the client can read its code', () => {
    expect(decodeProblem(bytes('{"code":"TOKEN_INVALID"}'), {}, 400)).toEqual({ code: 'TOKEN_INVALID' });
  });

  it('gives an empty problem when a failed answer is not JSON', () => {
    expect(decodeProblem(bytes('<html>'), {}, 502)).toEqual({});
  });

  it('leaves the bytes of a successful download untouched', () => {
    const zip = bytes('PK');

    expect(decodeProblem(zip, {}, 200)).toBe(zip);
  });
});
