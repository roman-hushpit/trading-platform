import { z } from 'zod';

/** RFC 9457 body that GlobalExceptionHandler returns for every error. */
const problemSchema = z.object({
  detail: z.string().optional(),
  code: z.string().optional(),
  violations: z.array(z.string()).optional(),
});

/** The server answered, but with an error status. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string | undefined;
  readonly violations: string[];

  constructor(status: number, body: unknown) {
    const problem = problemSchema.safeParse(body).data;
    super(problem?.detail ?? `HTTP ${status}`);
    this.name = 'ApiError';
    this.status = status;
    this.code = problem?.code;
    this.violations = problem?.violations ?? [];
  }

  /** 4xx: the request itself is wrong, so sending it again cannot help. */
  get isClientError(): boolean {
    return this.status >= 400 && this.status < 500;
  }
}

/** The server answered successfully, but the body does not match the schema: the contract has changed. */
export class InvalidResponseError extends Error {
  constructor(path: string, cause: z.ZodError) {
    const fields = cause.issues.map((issue) => issue.path.join('.') || 'body');
    super(`${path}: unexpected ${fields.join(', ')}`, { cause });
    this.name = 'InvalidResponseError';
  }
}

/** True if the same request may succeed later: the server is unreachable or has failed (5xx). */
export function isRetryable(error: Error): boolean {
  if (error instanceof InvalidResponseError) {
    return false;
  }
  return !(error instanceof ApiError && error.isClientError);
}

interface RequestOptions {
  /** Leave it out when the response is the same for every user. */
  userId?: string;
  signal?: AbortSignal;
}

interface GetOptions<T> extends RequestOptions {
  schema: z.ZodType<T>;
}

/** Sends a GET and checks that the response matches the schema. */
export async function apiGet<T>(path: string, options: GetOptions<T>): Promise<T> {
  const body = await send('GET', path, options);

  const result = options.schema.safeParse(body);
  if (!result.success) {
    throw new InvalidResponseError(path, result.error);
  }
  return result.data;
}

/** Sends a DELETE. A successful response has no body to read. */
export async function apiDelete(path: string, options: RequestOptions): Promise<void> {
  await send('DELETE', path, options);
}

async function send(method: string, path: string, options: RequestOptions): Promise<unknown> {
  const response = await fetch(path, {
    method,
    headers: options.userId === undefined ? {} : { 'X-USER-ID': options.userId },
    signal: options.signal,
  });

  // No body is normal: 202 and 204 never have one, and the Vite proxy sends an empty 500
  // when the backend is down. An apiGet without a body fails later, on the schema.
  const body: unknown = await response.json().catch(() => null);

  if (!response.ok) {
    throw new ApiError(response.status, body);
  }
  return body;
}
