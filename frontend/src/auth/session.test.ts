import { afterEach, describe, expect, it, vi } from 'vitest';

import { landing, navigation, usersPath } from './access';
import {
  authorized,
  changePassword,
  initialize,
  login,
  logout,
  session,
  signedIn,
  updateProfile,
} from './session';

const user = { username: 'example' };
const credentials = { ...user, tenantCode: 'test', password: 'test-only' };
const menu = { path: usersPath, component: '/et/system/user/index' };
const codes = ['sys:user:page'];
const links = [{ path: usersPath, title: '用户管理' }];
const reply = (data: unknown, code = 200) => Response.json({ data, code });

afterEach(async () => {
  vi.stubGlobal('fetch', async () => reply(null));
  await logout();
  vi.unstubAllGlobals();
});

describe('navigation', () => {
  it('requires a registered view, a visible menu and the permission', () => {
    const parent = { path: '/sys', children: [menu] };
    expect(navigation([parent], codes)).toEqual(links);
    expect(navigation([parent], [])).toEqual([]);
    expect(navigation([{ ...parent, status: false }], codes)).toEqual([]);
    expect(navigation([{ ...menu, component: 'other' }], codes)).toEqual([]);
    expect(navigation([{ ...menu, visible: false }], codes)).toEqual([]);
  });

  it('limits login redirects to accessible local pages', () => {
    expect(landing('//outside.test', links)).toBe(usersPath);
    expect(landing(usersPath, [])).toBe('/account');
    expect(landing('/account', links)).toBe('/account');
    const role = {
      path: '/system/role',
      component: '/et/system/auth/role/index',
    };
    const all = navigation([role, menu, role], ['sys:role:page', ...codes]);
    expect(all.map((item) => item.path)).toEqual([role.path, usersPath]);
    expect(landing(usersPath, all)).toBe(usersPath);
    expect(landing('/plat/menu', all)).toBe(role.path);
  });
});

describe('account changes', () => {
  it('only updates editable fields and reads the saved profile back', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(reply({ accessToken: 'current' }))
      .mockResolvedValueOnce(reply({ ...user, userId: 1, nickname: 'before' }))
      .mockResolvedValueOnce(reply(codes))
      .mockResolvedValueOnce(reply([menu]))
      .mockResolvedValueOnce(reply(null))
      .mockResolvedValueOnce(
        reply({ ...user, userId: 1, nickname: 'after', description: 'updated' }),
      );
    vi.stubGlobal('fetch', fetch);
    await login(credentials);
    await initialize();
    await updateProfile('after', 'updated');
    expect(fetch.mock.calls[4]?.[0]).toBe('/api/iam/token/change_info');
    expect(JSON.parse(fetch.mock.calls[4]?.[1].body)).toEqual({
      nickname: 'after',
      description: 'updated',
    });
    expect(session.value?.user.nickname).toBe('after');
    expect(session.value?.links).toEqual(links);
  });

  it('retains login on rejected password change and clears it on success', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(reply({ accessToken: 'current' }))
      .mockResolvedValueOnce(reply(null, 400))
      .mockResolvedValueOnce(reply(null));
    vi.stubGlobal('fetch', fetch);
    await login(credentials);
    const valid = 'TestOnly!4';
    await expect(changePassword('old', valid, 'typo')).rejects.toMatchObject({ code: 400 });
    await expect(changePassword('old', 'weak', 'weak')).rejects.toMatchObject({ code: 400 });
    expect(fetch).toHaveBeenCalledTimes(1);
    const changed = vi.fn();
    await expect(changePassword('old', valid, valid, changed)).rejects.toMatchObject({ code: 400 });
    expect(changed).not.toHaveBeenCalled();
    expect(signedIn.value).toBe(true);
    await changePassword('old', valid, valid, changed);
    expect(changed).toHaveBeenCalledOnce();
    expect(fetch.mock.lastCall?.[0]).toBe('/api/iam/token/change_password');
    expect(signedIn.value).toBe(false);
    expect(sessionStorage.getItem('aha.console.session')).toBeNull();
  });
  it('sends public registration and opens access only after all three reads succeed', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(reply({ accessToken: 'first' }))
      .mockResolvedValueOnce(reply(user))
      .mockResolvedValueOnce(reply(codes))
      .mockResolvedValueOnce(reply(null, 503));
    vi.stubGlobal('fetch', fetch);
    await login(credentials);
    expect(JSON.parse(fetch.mock.calls[0][1].body)).toEqual({
      ...credentials,
      clientId: 'aha-admin-web',
      loginType: 'password',
      webLogin: { operationSecret: expect.stringMatching(/^[\w-]{43}$/) },
    });
    await expect(initialize()).rejects.toMatchObject({ code: 503 });
    expect(signedIn.value).toBe(true);
    expect(session.value).toBeUndefined();
    fetch
      .mockResolvedValueOnce(reply(user))
      .mockResolvedValueOnce(reply(codes))
      .mockResolvedValueOnce(reply([menu]));
    await initialize();
    expect(session.value?.links).toEqual(links);
  });

  it('provides the current session only when signing in again', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(reply({ accessToken: 'first' }))
      .mockResolvedValueOnce(reply({ accessToken: 'second' }));
    vi.stubGlobal('fetch', fetch);
    await login(credentials);
    await login(credentials);
    const proof = JSON.parse(fetch.mock.calls[1][1].body).webLogin;
    expect(proof.previousToken).toBe('first');
    expect(proof.operationSecret).not.toBe(
      JSON.parse(fetch.mock.calls[0][1].body).webLogin.operationSecret,
    );
  });

  it('ignores delayed unauthorized responses belonging to another login', async () => {
    let finish!: (response: Response) => void;
    const delayed = new Promise<Response>((resolve) => {
      finish = resolve;
    });
    vi.stubGlobal(
      'fetch',
      vi
        .fn()
        .mockResolvedValueOnce(reply({ accessToken: 'first' }))
        .mockReturnValueOnce(delayed)
        .mockResolvedValueOnce(reply(null))
        .mockResolvedValueOnce(reply({ accessToken: 'second' }))
        .mockResolvedValueOnce(reply(null, 401)),
    );
    await login(credentials);
    const old = authorized('/users/page');
    await logout();
    await login(credentials);
    finish(reply(null, 401));
    await expect(old).rejects.toMatchObject({ code: 401 });
    expect(signedIn.value).toBe(true);
    await expect(authorized('/token/userinfo')).rejects.toMatchObject({
      code: 401,
    });
    expect(signedIn.value).toBe(false);
  });
});
