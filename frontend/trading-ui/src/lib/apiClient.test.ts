import { describe, expect, it, vi } from 'vitest';
import { z } from 'zod';
import { ApiError, apiGet, InvalidResponseError, isRetryable } from './apiClient';

const options = { userId: 'user-1', schema: z.object({ value: z.number() }) };

function respondWith(body: BodyInit | null, status = 200) {
  return vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(body, { status }));
}

describe('apiGet', () => {
  it('sends the user id and returns the parsed body', async () => {
    const fetchSpy = respondWith('{"value": 7}');

    await expect(apiGet('/api/test', options)).resolves.toEqual({ value: 7 });
    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/test',
      expect.objectContaining({ headers: { 'X-USER-ID': 'user-1' } }),
    );
  });

  it('turns a problem response into an ApiError', async () => {
    respondWith('{"detail": "Nope", "code": "UNAUTHORIZED_ACCESS"}', 401);

    await expect(apiGet('/api/test', options)).rejects.toMatchObject({
      message: 'Nope',
      status: 401,
      code: 'UNAUTHORIZED_ACCESS',
      isClientError: true,
    });
  });

  it('survives an error without a body', async () => {
    respondWith(null, 500);

    await expect(apiGet('/api/test', options)).rejects.toMatchObject({
      message: 'HTTP 500',
      isClientError: false,
    });
  });

  it('rejects a body that does not match the schema', async () => {
    respondWith('{"value": "seven"}');

    const error = await apiGet('/api/test', options).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(InvalidResponseError);
    expect(error).toMatchObject({ message: '/api/test: unexpected value' });
  });
});

describe('isRetryable', () => {
  const invalidResponse = new InvalidResponseError('/api/test', new z.ZodError([]));

  it.each([
    ['network failure', new TypeError('Failed to fetch'), true],
    ['5xx', new ApiError(500, null), true],
    ['4xx', new ApiError(401, null), false],
    ['unexpected body', invalidResponse, false],
  ])('%s', (_name, error, expected) => {
    expect(isRetryable(error)).toBe(expected);
  });
});
