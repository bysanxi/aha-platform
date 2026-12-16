import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, expect, it, vi } from 'vitest';
import type { Ref } from 'vue';
import { createMemoryHistory, createRouter } from 'vue-router';
import App from './App.vue';
import { ApiError } from './api/http';
import { initialize, session } from './auth/session';
import { t } from './i18n';

vi.mock('./auth/session', async () => {
  const { ref } = await import('vue');
  return { initialize: vi.fn(), signedIn: ref(true), session: ref(), logout: vi.fn() };
});

const context = session as Ref<typeof session.value>;
const load = vi.mocked(initialize);

function open() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: ['/', '/account'].map((path) => ({ path, component: { template: '<div />' } })),
  });
  return mount(App, { global: { plugins: [router], stubs: { Account: true } } });
}

afterEach(() => {
  context.value = undefined;
  vi.useRealTimers();
  vi.resetAllMocks();
});

it('keeps startup quiet before the router is ready and during a quick refresh', async () => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
  let finish!: () => void;
  load.mockImplementation(
    () =>
      new Promise((resolve) => {
        finish = resolve;
      }),
  );
  const view = open();
  expect(view.find('button').exists()).toBe(false);
  await flushPromises();
  await vi.advanceTimersByTimeAsync(200);
  expect(load).toHaveBeenCalledOnce();
  expect(view.text()).not.toContain(t('nav.loading'));
  expect(view.text()).not.toContain(t('tasks.retry'));

  context.value = {
    codes: [],
    links: [],
    user: {
      username: 'example',
      userId: 1,
      nickname: '示例',
      tenantCode: 'test',
      tenantName: '测试',
    },
  };
  finish();
  await flushPromises();
  await vi.advanceTimersByTimeAsync(400);
  expect(view.text()).toContain('Aha Platform');
  expect(view.text()).not.toContain(t('nav.loading'));
  expect(view.text()).not.toContain(t('tasks.retry'));
  view.unmount();
});

it('shows progress for a slow request and makes retry available after failure', async () => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
  let fail!: (error: ApiError) => void;
  load.mockImplementation(
    () =>
      new Promise((_, reject) => {
        fail = reject;
      }),
  );
  const view = open();
  await flushPromises();
  await vi.advanceTimersByTimeAsync(400);
  expect(view.get('[role=status]').text()).toBe(t('nav.loading'));
  expect(view.find('button').exists()).toBe(false);

  fail(new ApiError(503, '服务暂不可用'));
  await flushPromises();
  expect(view.get('[role=alert]').text()).toBe('服务暂不可用');
  expect(view.get('button.primary').text()).toBe(t('tasks.retry'));
  await view.get('button.primary').trigger('click');
  expect(load).toHaveBeenCalledTimes(2);
  expect(view.find('button').exists()).toBe(false);
  expect(view.text()).not.toContain(t('nav.loading'));
  fail(new ApiError(503, '服务暂不可用'));
  await flushPromises();
  view.unmount();
});
