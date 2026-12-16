import { t } from '../i18n';
import { authorized } from '../auth/session';
import { ApiError } from './http';

export const gatewayTitles = {
  get route() {
    return t('nav.routes');
  },
  get limit() {
    return t('nav.limits');
  },
  get blacklist() {
    return t('nav.blacklist');
  },
};
export type Kind = keyof typeof gatewayTitles;
export type Action = 'add' | 'delete' | 'detail' | 'edit' | 'offline' | 'publish';
export type Rule = {
  blacklist?: boolean;
  createTime?: string;
  description?: string;
  dynamic?: boolean;
  endTime?: string;
  filters?: { args: { key: string; value: string }[]; name: string }[];
  id: string;
  ip?: string;
  method?: string;
  name?: string;
  order?: number;
  path?: string;
  predicates?: { args: string[]; name: string }[];
  range?: number;
  registered?: boolean;
  startTime?: string;
  status: boolean;
  total?: number;
  uri?: string;
  visits?: number;
};
function endpoint(kind: Kind) {
  return `/gateway/rules/${{ route: 'routes', limit: 'limits', blacklist: 'blacklist' }[kind]}`;
}
export function editable(kind: Kind, row: Rule) {
  if (kind !== 'route') return true;
  return (
    row.dynamic === true &&
    !row.status &&
    row.predicates?.length === 1 &&
    row.predicates[0]?.name === 'Path' &&
    (row.filters?.length ?? 0) <= 1 &&
    (!row.filters?.length ||
      (row.filters[0]?.name === 'StripPrefix' && row.filters[0]?.args?.[0]?.key === 'parts'))
  );
}
export async function listRules(kind: Kind, signal: AbortSignal) {
  const result = await authorized<Rule[] | { records: Rule[] }>(
    endpoint(kind),
    'GET',
    undefined,
    signal,
  );
  const rows = Array.isArray(result) ? result : result?.records;
  if (!Array.isArray(rows)) throw new ApiError(502, t('errors.gateway'));
  return rows;
}
export function saveRule(kind: Kind, action: Action, row: Rule | undefined, fields: Partial<Rule>) {
  const path = endpoint(kind);
  if (
    action === 'detail' ||
    (action !== 'add' && !row) ||
    (kind === 'route' && row?.dynamic === false)
  )
    throw new ApiError(403, t('errors.readonly'));
  const target = `${path}/${encodeURIComponent(row?.id ?? '')}`;
  if (action === 'delete') return authorized(target, 'DELETE');
  if (action === 'publish' || action === 'offline')
    return authorized(`${target}/${String(action === 'publish')}`, 'PATCH');
  if (action === 'edit' && kind === 'limit') return authorized(target, 'PUT', fields);
  return authorized(path, 'POST', fields);
}
export function localTime(value?: string) {
  if (!value) return '';
  const d = new Date(value);
  return new Date(d.getTime() - d.getTimezoneOffset() * 60_000).toISOString().slice(0, 19);
}
export function paths(row: Rule) {
  return row.predicates?.find((p) => p.name === 'Path')?.args?.join(', ') || row.path || '';
}
