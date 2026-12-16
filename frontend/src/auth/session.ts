import { t } from '../i18n';
import type { Link, MenuNode } from './access';

import { computed, shallowRef } from 'vue';

import { ApiError, request } from '../api/http';
import { navigation } from './access';

type Identity = {
  description?: string;
  email?: string;
  mobile?: string;
  nickname: string;
  tenantCode: string;
  tenantName: string;
  userId: number | string;
  username: string;
};
type Credentials = { password: string; tenantCode: string; username: string };
type Context = { codes: string[]; links: Link[]; user: Identity };

const key = 'aha.console.session';
const token = shallowRef(sessionStorage.getItem(key) || '');
const current = shallowRef<Context>();
export const session = computed(() => current.value);
export const signedIn = computed(() => !!token.value);
let generation = 0;
let initialization = 0;
let retry: undefined | { account: string; secret: string; until: number };

export function can(permission: string) {
  return current.value?.codes.includes(permission) === true;
}

function replace(value = '') {
  generation++;
  retry = undefined;
  current.value = undefined;
  token.value = value;
  if (value) sessionStorage.setItem(key, value);
  else sessionStorage.removeItem(key);
}

export async function authorized<T>(
  path: string,
  method = 'GET',
  body?: unknown,
  signal?: AbortSignal,
) {
  const active = generation;
  if (!token.value) throw new ApiError(401, t('errors.signIn'));
  try {
    const data = await request<T>(path, token.value, method, body, signal);
    if (active !== generation) throw new DOMException('Session changed', 'AbortError');
    return data;
  } catch (error) {
    if (active === generation && error instanceof ApiError && error.code === 401) replace();
    throw error;
  }
}

export async function login(input: Credentials) {
  const active = generation;
  const account = JSON.stringify([input.tenantCode, input.username]);
  if (!retry || retry.account !== account || retry.until <= Date.now()) {
    const bytes = crypto.getRandomValues(new Uint8Array(32));
    const secret = btoa(String.fromCodePoint(...bytes))
      .slice(0, 43)
      .replaceAll('+', '-')
      .replaceAll('/', '_');
    retry = { account, until: Date.now() + 90_000, secret };
  }
  const result = await request<{ accessToken: string }>('/token/login', '', 'POST', {
    ...input,
    clientId: 'aha-admin-web',
    loginType: 'password',
    webLogin: {
      operationSecret: retry.secret,
      previousToken: token.value || undefined,
    },
  });
  if (!result?.accessToken) throw new ApiError(502, t('errors.loginResponse'));
  if (active === generation) replace(result.accessToken);
}

export async function initialize() {
  const active = generation;
  const attempt = ++initialization;
  const [user, codes, menus] = await Promise.all([
    authorized<Identity>('/token/userinfo'),
    authorized<string[]>('/token/func_permissions'),
    authorized<MenuNode[]>('/resources/router?status=true'),
  ]);
  if (active !== generation || attempt !== initialization) return;
  if (!user?.username || !Array.isArray(codes) || !Array.isArray(menus)) {
    throw new ApiError(502, t('errors.identity'));
  }
  current.value = { user, codes, links: navigation(menus, codes) };
}

export async function logout() {
  const previous = token.value;
  replace();
  if (previous) await request('/token/logout', previous, 'DELETE');
}

export async function updateProfile(nickname: string, description: string) {
  const active = generation;
  await authorized('/token/change_info', 'PUT', { nickname, description });
  const user = await authorized<Identity>('/token/userinfo');
  if (
    generation !== active ||
    !current.value ||
    !user?.username ||
    user.userId !== current.value.user.userId ||
    user.nickname !== nickname ||
    (user.description ?? '') !== description
  ) {
    throw new ApiError(409, t('errors.profile'));
  }
  current.value = { ...current.value, user };
}

export async function changePassword(
  currentPassword: string,
  newPassword: string,
  confirmPassword: string,
  onChanged?: () => void,
) {
  if (newPassword !== confirmPassword) throw new ApiError(400, t('errors.passwordMismatch'));
  if (!/^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[@$!%*?&])[A-Za-z\d@$!%*?&]{8,64}$/.test(newPassword))
    throw new ApiError(400, t('errors.invalidPassword', { symbols: '@$!%*?&' }));
  const active = generation;
  await authorized('/token/change_password', 'PUT', {
    currentPassword,
    newPassword,
    confirmPassword,
  });
  if (generation === active) {
    replace();
    onChanged?.();
  }
}
