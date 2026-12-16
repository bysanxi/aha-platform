import { locale, t } from '../i18n';
import json from 'json-bigint';

// MySQL bigint IDs can exceed Number.MAX_SAFE_INTEGER before a Vue component sees them.
const parser = json({ storeAsString: true });

export class ApiError extends Error {
  constructor(
    readonly code: number,
    message: string,
  ) {
    super(message);
  }
}

export function errorText(error: unknown) {
  return error instanceof ApiError ? error.message : t('errors.unavailable');
}

export async function request<T>(
  path: string,
  token: string,
  method = 'GET',
  body?: unknown,
  signal?: AbortSignal,
): Promise<T> {
  const headers = new Headers({
    'Accept-Language': locale.value,
    'x-request-id': crypto.randomUUID(),
  });
  if (token) headers.set('Authorization', `Bearer ${token}`);
  if (body !== undefined) headers.set('Content-Type', 'application/json');
  const prefix = path.startsWith('/gateway/') ? '/api' : '/api/iam';
  const response = await fetch(`${prefix}${path}`, {
    headers,
    method,
    body: JSON.stringify(body),
    cache: 'no-store',
    redirect: 'error',
    signal: signal
      ? AbortSignal.any([signal, AbortSignal.timeout(20_000)])
      : AbortSignal.timeout(20_000),
  });
  const text = await response.text();
  let result: undefined | { code: number; data: T; message?: string };
  try {
    result = parser.parse(text) as typeof result;
  } catch {
    if (response.ok) throw new ApiError(502, t('errors.invalidResponse'));
  }
  const code = response.ok ? result?.code : response.status;
  if (code !== 200 || !result) {
    if (code === 403) throw new ApiError(403, t('errors.forbidden'));
    if (!code || code >= 500) throw new ApiError(code || 502, t('errors.unavailable'));
    throw new ApiError(code, result?.message || t('errors.request'));
  }
  if (
    path.startsWith('/gateway/rules/') &&
    response.headers.get('X-Aha-Gateway-Management') !== '1'
  ) {
    throw new ApiError(502, t('errors.gatewayVersion'));
  }
  return result.data;
}
