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

interface GetOptions<T> {
  userId: string;
  schema: z.ZodType<T>;
  signal?: AbortSignal;
}

/** Sends a GET as the given user and checks that the response matches the schema. */
export async function apiGet<T>(path: string, options: GetOptions<T>): Promise<T> {
  const response = await fetch(path, {
    headers: { 'X-USER-ID': options.userId },
    signal: options.signal,
  });

  // Not every error has a JSON body: the Vite proxy sends an empty 500 when the backend is down.
  const body: unknown = await response.json().catch(() => null);

  if (!response.ok) {
    throw new ApiError(response.status, body);
  }

  const result = options.schema.safeParse(body);
  if (!result.success) {
    throw new InvalidResponseError(path, result.error);
  }
  return result.data;
}
