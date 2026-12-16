import { t } from '../i18n';
import type { Id } from './users';

import { authorized } from '../auth/session';

export type Organization = {
  children?: Organization[];
  description?: string;
  id: Id;
  label: string;
  parentId: Id;
  sequence: number;
  status: boolean;
  tel?: string;
};
export const kinds = {
  get directory() {
    return t('tree.directory');
  },
  get menu() {
    return t('workspaceLayout.menu');
  },
  get button() {
    return t('tree.button');
  },
  get link() {
    return t('tree.link');
  },
  get iframe() {
    return t('tree.iframe');
  },
};
export type Resource = {
  children?: Resource[];
  clientId?: string;
  component?: string;
  description?: string;
  icon?: string;
  id: Id;
  keepAlive?: boolean;
  parentId: Id;
  path?: string;
  permission?: string;
  sequence: number;
  shared?: boolean;
  status: boolean;
  title: string;
  type: keyof typeof kinds;
  url?: string;
  visible?: boolean;
};
export const scopes: Record<number, string> = {
  get 10() {
    return t('roles.personal');
  },
  get 20() {
    return t('roles.custom');
  },
  get 30() {
    return t('roles.own');
  },
  get 40() {
    return t('roles.subtree');
  },
  get 50() {
    return t('roles.tenant');
  },
};
export type Role = {
  code: string;
  description?: string;
  id: Id;
  name: string;
  orgIdList?: Id[];
  readonly?: boolean;
  scopeType: number;
  status: boolean;
  superRole?: boolean;
};
export type Tenant = {
  alias?: string;
  code: string;
  contactPerson: string;
  contactPhone: string;
  description?: string;
  email?: string;
  id: Id;
  logo?: string;
  name: string;
  status: boolean;
  type: number;
};
export type Members = {
  originTargetKeys: Id[];
  userRoleDetails: { id: Id; nickname: string; username: string }[];
};
export type Grants = { buttonIdList: Id[]; menuIdList: Id[] };
export type Initialization = {
  admins: number;
  grants: number;
  roles: number;
  roots: number;
  users: number;
};
type Query = {
  code?: string;
  current: number;
  name?: string;
  scopeType?: number;
  size: number;
  status?: boolean;
  type?: number;
};
type Page<T> = { records: T[]; total: number };
export type TreeKind = 'org' | 'resources';
export type ListKind = 'roles' | 'tenants';

export function treeRows<T extends { children?: T[] }>(
  nodes: T[],
  depth = 0,
): { depth: number; node: T }[] {
  return nodes.flatMap((node) => [{ node, depth }, ...treeRows(node.children ?? [], depth + 1)]);
}

export function grantIds(grants: Grants) {
  return [...new Set([...grants.menuIdList, ...grants.buttonIdList].map(String))];
}

export const iam = {
  orgs: (signal?: AbortSignal) =>
    authorized<Organization[]>('/org/trees', 'GET', undefined, signal),
  resources: (signal?: AbortSignal) =>
    authorized<Resource[]>('/resources/trees', 'GET', undefined, signal),
  roles: (query: Query, signal: AbortSignal) =>
    authorized<Page<Role>>('/roles/page', 'POST', query, signal),
  // TenantPageReq uses 1/0, while tenant edits and role filters use booleans.
  tenants: ({ status, ...query }: Query, signal: AbortSignal) =>
    authorized<Page<Tenant>>(
      '/tenants/page',
      'POST',
      status === undefined ? query : { ...query, status: Number(status) },
      signal,
    ),
  detail: (id: Id) => authorized<Role>(`/roles/${id}/detail`),
  members: (id: Id) => authorized<Members>(`/roles/${id}/users`),
  grants: (id: Id) => authorized<Grants>(`/roles/${id}/permissions`),
  setMembers: (id: Id, userIdList: string[]) =>
    authorized(`/roles/${id}/assign-users`, 'PUT', { userIdList }),
  setGrants: (id: Id, resIdList: string[]) =>
    authorized(`/roles/${id}/assign-resources`, 'PUT', { resIdList }),
  init: (id: Id) => authorized(`/tenants/${id}/init-sql-script`, 'PUT'),
  status: (id: Id) => authorized<Initialization>(`/tenants/${id}/init-status`),
  remove: (kind: ListKind | TreeKind, id: Id) => authorized(`/${kind}/${id}`, 'DELETE'),
  save: (kind: ListKind | TreeKind, id: Id | undefined, fields: object) =>
    id === undefined
      ? authorized(`/${kind}/create`, 'POST', fields)
      : authorized(`/${kind}/${id}${kind === 'roles' ? '' : '/modify'}`, 'PUT', fields),
};
