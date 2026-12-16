import { authorized } from '../auth/session';

export type Id = number | string;
export type Org = { children?: Org[]; id: Id; label: string };
export type UserFields = {
  description?: string;
  email?: string;
  mobile: string;
  nickname: string;
  orgId?: Id;
  sex: string;
  status: boolean;
};
export type User = UserFields & {
  createTime?: string;
  id: Id;
  orgName?: string;
  readonly?: boolean;
  username: string;
};
export type Page = {
  current: number;
  records: User[];
  size: number;
  total: number;
};
export type Query = {
  current: number;
  email?: string;
  mobile?: string;
  nickname?: string;
  orgId?: Id;
  size: number;
  status?: boolean;
  username?: string;
};

export function flatten(nodes: Org[], depth = 0): { id: Id; label: string }[] {
  return nodes.flatMap((node) => [
    { id: node.id, label: '\u3000'.repeat(depth) + node.label },
    ...flatten(node.children || [], depth + 1),
  ]);
}

export const users = {
  orgs: () => authorized<Org[]>('/org/trees'),
  page: (query: Query, signal: AbortSignal) =>
    authorized<Page>('/users/page', 'POST', query, signal),
  create: (fields: UserFields & { password: string; username: string }) =>
    authorized('/users/create', 'POST', fields),
  edit: (id: Id, fields: UserFields) =>
    authorized(`/users/${id}`, 'PUT', fields),
  remove: (id: Id) => authorized(`/users/${id}`, 'DELETE'),
  reset: (id: Id) =>
    authorized<{ temporaryPassword: string }>(
      `/users/${id}/reset-password`,
      'PUT',
    ),
};
