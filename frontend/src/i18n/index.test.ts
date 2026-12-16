import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import { afterEach, expect, it, vi } from 'vitest';
import { request } from '../api/http';
import { navigation, usersPath } from '../auth/access';
import en from '../locales/en.json';
import zhCN from '../locales/zh-CN.json';
import Login from '../views/Login.vue';
import { locale, setAppLocale, t } from './index';

afterEach(() => {
  setAppLocale('zh-CN');
  vi.unstubAllGlobals();
});

it('keeps both dictionaries and their named parameters in sync', () => {
  function parameters(messages: Record<string, Record<string, string>>) {
    return Object.fromEntries(
      Object.entries(messages).flatMap(([section, entries]) =>
        Object.entries(entries).map(([key, message]) => {
          expect(message.trim()).not.toBe('');
          return [section + '.' + key, (message.match(/\{\w+\}/g) ?? []).sort()];
        }),
      ),
    );
  }
  expect(parameters(en)).toEqual(parameters(zhCN));
});

it('changes the language in place and keeps the form and authorized navigation', async () => {
  const links = navigation(
    [{ path: usersPath, component: '/et/system/user/index', title: '用户管理' }],
    ['sys:user:page'],
  );
  const login = mount(Login, { props: { notice: '' } });
  const username = login.get('input[autocomplete="username"]');
  await username.setValue('example');
  const language = login.get('[role=combobox][aria-label="语言"]');
  await language.trigger('click');
  await language.trigger('keydown', { key: 'End' });
  await language.trigger('keydown', { key: 'Enter' });
  expect(document.documentElement.lang).toBe('en');
  expect(localStorage.getItem('aha.locale')).toBe('en');
  expect(links[0].title).toBe('Users');
  expect(login.get('button.primary').text()).toBe('Sign in');
  expect((username.element as HTMLInputElement).value).toBe('example');
  setAppLocale('zh-CN');
  await nextTick();
  expect(links[0].title).toBe('用户管理');
  expect(login.get('button.primary').text()).toBe('登录');
  login.unmount();
});

it('uses the selected locale for each request and formats the reference pagination text', async () => {
  const languages: (string | null)[] = [];
  vi.stubGlobal('fetch', async (_url: string, init: RequestInit) => {
    languages.push(new Headers(init.headers).get('Accept-Language'));
    return Response.json({ code: 200, data: [] });
  });
  for (const value of ['en', 'zh-CN'] as const) {
    setAppLocale(value);
    expect(locale.value).toBe(value);
    await request('/users/page', 'test');
    expect(t('tasks.showing', { start: 1, end: 10, total: 23 })).toBe(
      value === 'en' ? 'Showing 1-10 of 23' : '显示 1-10，共 23 条',
    );
  }
  expect(languages).toEqual(['en', 'zh-CN']);
});
