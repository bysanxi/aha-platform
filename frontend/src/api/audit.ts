import { t } from '../i18n';
import { authorized } from '../auth/session';
import { ApiError } from './http';
import type { Id } from './users';

export type AuditKind = 'login' | 'opt';
type Filters = {
  current: number;
  size: number;
  platform: string;
  principal: string;
  nickname: string;
  httpMethod: string;
  status: string;
};
export type AuditRow = {
  id: Id;
  createName?: string;
  principal?: string;
  createTime?: string;
  ip?: string;
  location?: string;
  platform?: string;
  browser?: string;
  os?: string;
  loginType?: string;
  clientId?: string;
  module?: string;
  description?: string;
  httpMethod?: string;
  startTime?: string;
  endTime?: string;
  status?: boolean;
  duration?: number;
};
export async function auditPage(kind: AuditKind, filters: Filters, signal: AbortSignal) {
  const params = new URLSearchParams({
    current: String(filters.current),
    size: String(filters.size),
  });
  const keys =
    kind === 'login' ? (['principal', 'nickname'] as const) : (['httpMethod', 'status'] as const);
  for (const key of ['platform', ...keys] as const) {
    const value = filters[key].trim();
    if (value) params.set(key, value);
  }
  const endpoint = kind === 'login' ? '/login_logs' : '/opt-logs';
  const data = await authorized<{ records: AuditRow[]; total: number }>(
    `${endpoint}?${params}`,
    'GET',
    undefined,
    signal,
  );
  if (
    !Array.isArray(data?.records) ||
    !Number.isSafeInteger(Number(data.total)) ||
    Number(data.total) < 0
  )
    throw new ApiError(502, t('errors.audit'));
  // Keep only fields used by the list and details, including during a rolling upgrade.
  const records = data.records.map(
    ({
      id,
      createName,
      principal,
      createTime,
      ip,
      location,
      platform,
      browser,
      os,
      loginType,
      clientId,
      module,
      description,
      httpMethod,
      startTime,
      endTime,
      status,
      duration,
    }) => ({
      id,
      createName,
      principal,
      createTime,
      ip,
      location,
      platform,
      browser,
      os,
      loginType,
      clientId,
      module,
      description,
      httpMethod,
      startTime,
      endTime,
      status,
      duration,
    }),
  );
  return { records, total: Number(data.total) };
}
export function displayTime(value?: string) {
  if (!value) return '—';
  const time = new Date(value);
  if (!Number.isFinite(time.getTime())) return '—';
  return new Date(time.getTime() - time.getTimezoneOffset() * 60000)
    .toISOString()
    .slice(0, 19)
    .replace('T', ' ');
}
