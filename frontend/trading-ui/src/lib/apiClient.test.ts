import { describe, expect, it, vi } from 'vitest';
import { z } from 'zod';
import { ApiError, apiDelete, apiGet, InvalidResponseError, isRetryable } from './apiClient';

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

  it('sends no user id when there is none', async () => {
    const fetchSpy = respondWith('{"value": 7}');

    await apiGet('/api/test', { schema: options.schema });

    expect(fetchSpy).toHaveBeenCalledWith('/api/test', expect.objectContaining({ headers: {} }));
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

describe('apiDelete', () => {
  const user = { userId: 'user-1' };

  it.each([202, 204])('accepts %i without a body', async (status) => {
    const fetchSpy = respondWith(null, status);

    await expect(apiDelete('/api/test/1', user)).resolves.toBeUndefined();
    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/test/1',
      expect.objectContaining({ method: 'DELETE', headers: { 'X-USER-ID': 'user-1' } }),
    );
  });

  it('keeps the reason of a refusal', async () => {
    respondWith('{"detail": "Order is already filled"}', 409);

    await expect(apiDelete('/api/test/1', user)).rejects.toMatchObject({
      message: 'Order is already filled',
      status: 409,
    });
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
