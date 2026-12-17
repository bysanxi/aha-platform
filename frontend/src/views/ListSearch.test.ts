import { mount } from '@vue/test-utils';
import { afterEach, expect, it, vi } from 'vitest';
import { defineComponent, ref } from 'vue';
import ListSearch from './ListSearch.vue';

afterEach(() => vi.useRealTimers());

it('opens on demand, debounces typing, and submits immediately on Enter or clear', async () => {
  vi.useFakeTimers();
  const keyword = ref('');
  const search = vi.fn();
  const view = mount(
    defineComponent({
      components: { ListSearch },
      setup: () => ({ keyword, search }),
      template:
        '<ListSearch v-model="keyword" label="搜索用户" :delay="300" @search="search(keyword)" />',
    }),
    { attachTo: document.body },
  );
  const trigger = view.get('button[aria-expanded]');
  expect(trigger.attributes('aria-expanded')).toBe('false');
  await trigger.trigger('click');
  const input = view.get('input');
  await input.setValue('王');
  await vi.advanceTimersByTimeAsync(150);
  await input.setValue('王明');
  await vi.advanceTimersByTimeAsync(299);
  expect(search).not.toHaveBeenCalled();
  await vi.advanceTimersByTimeAsync(1);
  expect(search).toHaveBeenCalledExactlyOnceWith('王明');
  await input.setValue('李明');
  await input.trigger('keydown', { key: 'Enter' });
  await vi.advanceTimersByTimeAsync(300);
  expect(search).toHaveBeenCalledTimes(2);
  expect(search).toHaveBeenLastCalledWith('李明');
  const clear = view.get<HTMLButtonElement>('button[aria-label="清除搜索"]');
  clear.element.focus();
  await clear.trigger('click');
  expect(search).toHaveBeenLastCalledWith('');
  expect(document.activeElement).toBe(input.element);
  expect(trigger.attributes('aria-expanded')).toBe('true');
  await input.trigger('keydown', { key: 'Escape' });
  expect(trigger.attributes('aria-expanded')).toBe('false');
  view.unmount();
});
