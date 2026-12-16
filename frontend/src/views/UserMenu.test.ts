import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, expect, it } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import UserMenu from './UserMenu.vue';

async function mountMenu() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: ['/', '/account'].map((path) => ({ path, component: { template: '<div />' } })),
  });
  await router.push('/');
  return mount(UserMenu, {
    attachTo: document.body,
    props: { name: '平台管理员', tenant: '平台团队 · 0000' },
    global: { plugins: [router] },
  });
}
afterEach(() => document.body.replaceChildren());

it('shows account information as text and opens profile and logout through the menu', async () => {
  const view = await mountMenu();
  expect(view.text()).toContain('平台管理员');
  expect(view.text()).toContain('平台团队 · 0000');
  expect(view.find('a').exists()).toBe(false);
  await view.get('.avatar').trigger('click');
  expect(view.emitted('navigate')).toBeUndefined();
  expect(view.find('[role=menu]').exists()).toBe(false);
  expect(view.text()).not.toContain('退出登录');
  const button = view.get('[aria-haspopup=menu]');
  await button.trigger('click');
  expect(view.get('[role=menu] a').attributes('href')).toBe('/account');
  await view.get('[role=menu] a').trigger('click');
  await flushPromises();
  expect(view.emitted('navigate')).toHaveLength(1);
  expect(view.emitted('logout')).toBeUndefined();
  await button.trigger('click');
  const logout = view.get('[role=menu] > button');
  expect(logout.text()).toContain('退出登录');
  await logout.trigger('click');
  expect(view.emitted('logout')).toHaveLength(1);
  expect(button.attributes('aria-expanded')).toBe('false');
  view.unmount();
});

it('closes one menu level at a time and restores keyboard focus', async () => {
  const view = await mountMenu();
  const button = view.get('[aria-haspopup=menu]');
  await button.trigger('keydown', { key: 'ArrowDown' });
  await flushPromises();
  const appearance = view.get('[data-preference=theme]');
  expect(document.activeElement).toBe(appearance.element);
  await appearance.trigger('keydown', { key: 'ArrowRight' });
  await flushPromises();
  const current = view.get('[aria-checked=true]');
  expect(document.activeElement).toBe(current.element);
  await current.trigger('keydown', { key: 'Escape' });
  expect(view.findAll('[role=menu]')).toHaveLength(1);
  expect(document.activeElement).toBe(appearance.element);
  await appearance.trigger('keydown', { key: 'Escape' });
  expect(document.activeElement).toBe(button.element);
  expect(view.find('[role=menu]').exists()).toBe(false);
  view.unmount();
});
