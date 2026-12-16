import type { Rule } from './gateway';

import { flushPromises, mount } from '@vue/test-utils';

import { afterEach, describe, expect, it, vi } from 'vitest';

import { authorized, can } from '../auth/session';
import Gateway from '../views/Gateway.vue';
import { listRules, saveRule } from './gateway';
import { ApiError, request } from './http';

vi.mock('../auth/session', () => ({ authorized: vi.fn(), can: vi.fn() }));
const api = vi.mocked(authorized);
const row: Rule = {
  id: 'demo',
  status: false,
  name: 'demo-service',
  dynamic: true,
  uri: 'lb://demo-service',
  predicates: [{ name: 'Path', args: ['/demo/**'] }],
};
afterEach(() => {
  vi.unstubAllGlobals();
  vi.resetAllMocks();
});
describe('网关管理', () => {
  it('管理请求走同源网关路径，携带当前登录身份', async () => {
    const fetcher = vi
      .fn()
      .mockResolvedValueOnce(
        Response.json(
          { code: 200, data: [] },
          {
            headers: { 'X-Aha-Gateway-Management': '1' },
          },
        ),
      )
      .mockResolvedValueOnce(Response.json({ code: 200, data: [] }));
    vi.stubGlobal('fetch', fetcher);
    await request('/gateway/rules/blacklist', 'test');
    expect(fetcher.mock.calls[0]?.[0]).toBe('/api/gateway/rules/blacklist');
    expect(fetcher.mock.calls[0]?.[1].headers.get('authorization')).toBe('Bearer test');
    await expect(request('/gateway/rules/limits', 'test')).rejects.toMatchObject({ code: 502 });
  });
  it('兼容分页和列表，拒绝无效响应', async () => {
    const signal = new AbortController().signal;
    api
      .mockResolvedValueOnce({ records: [row] })
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce({});
    expect(await listRules('limit', signal)).toEqual([row]);
    expect(await listRules('blacklist', signal)).toEqual([]);
    await expect(listRules('route', signal)).rejects.toMatchObject({
      code: 502,
    });
  });
  it('只读账号能查看详情，无维护操作', async () => {
    api.mockResolvedValue({ records: [row] });
    const wrapper = mount(Gateway, { props: { kind: 'route' } });
    await flushPromises();
    expect(can).toHaveBeenCalledWith('dev:gateway:route:write');
    expect(
      wrapper
        .findAll('th')
        .slice(0, 3)
        .map((cell) => cell.text()),
    ).toEqual(['服务名称', '路由 ID', '目标地址']);
    expect(
      wrapper
        .findAll('tbody td')
        .slice(0, 3)
        .map((cell) => cell.text()),
    ).toEqual([row.name, row.id, row.uri]);
    expect(wrapper.text()).toContain('详情');
    expect(wrapper.find('button.primary').exists()).toBe(false);
    expect(wrapper.get('.actions').text()).toBe('详情');
    await wrapper.get('button.link.name').trigger('click');
    expect(wrapper.get('dialog').text()).toContain('服务名称');
    expect(wrapper.get('dialog').text()).toContain('路由 ID');
    expect(wrapper.get('dialog').text()).toContain('/demo/**');
    await wrapper.get('form').trigger('submit');
    expect(api).toHaveBeenCalledTimes(1);
    wrapper.unmount();
  });
  it('静态路由只读，失去服务注册的已发布路由仍允许下线', async () => {
    vi.mocked(can).mockReturnValue(true);
    api.mockResolvedValue({
      records: [
        { ...row, id: 'static', dynamic: false, status: true },
        { ...row, status: true, registered: false },
      ],
    });
    const wrapper = mount(Gateway, { props: { kind: 'route' } });
    await flushPromises();
    const rows = wrapper.findAll('tbody tr');
    expect(rows[0]?.text()).toContain('初始 · 只读');
    expect(rows[0]?.text()).not.toMatch(/编辑|下线|删除/);
    expect(rows[1]?.text()).toContain('未发现服务');
    expect(rows[1]?.text()).toContain('下线');
    expect(rows[1]?.text()).not.toMatch(/编辑|删除/);
    const search = wrapper.get('button[aria-controls][aria-label="搜索服务或路径"]');
    const input = wrapper.get('input[type="search"]');
    expect(search.attributes('aria-expanded')).toBe('false');
    await search.trigger('click');
    expect(search.attributes('aria-expanded')).toBe('true');
    await input.setValue('static');
    expect(wrapper.findAll('tbody tr')).toHaveLength(1);
    await input.setValue('');
    await input.trigger('keydown', { key: 'Escape' });
    expect(search.attributes('aria-expanded')).toBe('false');
    expect(wrapper.findAll('tbody tr')).toHaveLength(2);
    wrapper.unmount();
  });
  it('未部署接口时隐藏写操作', async () => {
    vi.mocked(can).mockReturnValue(true);
    api.mockRejectedValue(new ApiError(404, 'missing'));
    const wrapper = mount(Gateway, { props: { kind: 'route' } });
    await flushPromises();
    expect(wrapper.text()).toContain('未开放');
    expect(wrapper.text()).not.toContain('新增');
    wrapper.unmount();
  });
  it.each(['route', 'limit', 'blacklist'] as const)('刷新 %s 时保留表格和工具栏', async (kind) => {
    let finish!: (value: unknown) => void;
    vi.mocked(can).mockReturnValue(true);
    const rule = { ...row, path: '/demo/**', method: 'GET' };
    api.mockResolvedValueOnce([rule]).mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    );
    const view = mount(Gateway, { props: { kind } });
    await flushPromises();
    const table = view.get('table').element;
    const actions = view.get('.actions').text();
    await view.get('.toolbar-actions button.icon').trigger('click');
    expect(view.get('.user-list').attributes('aria-busy')).toBe('true');
    expect(view.get('table').element).toBe(table);
    expect(view.get('.actions').text()).toBe(actions);
    expect(view.get('.toolbar-actions .primary').attributes('disabled')).toBeDefined();
    finish([{ ...rule, name: 'updated-service', path: '/updated/**' }]);
    await flushPromises();
    expect(view.get('table').element).toBe(table);
    expect(view.get('tbody').text()).toContain(
      kind === 'route' ? 'updated-service' : '/updated/**',
    );
    expect(view.get('.toolbar-actions .primary').attributes('disabled')).toBeUndefined();
    view.unmount();
  });
  it('上下线、限流编辑和限访保存使用各自的接口约定', async () => {
    await saveRule('route', 'publish', row, {});
    expect(api).toHaveBeenLastCalledWith('/gateway/rules/routes/demo/true', 'PATCH');
    await saveRule('route', 'offline', row, {});
    expect(api).toHaveBeenLastCalledWith('/gateway/rules/routes/demo/false', 'PATCH');
    await saveRule('limit', 'edit', row, { total: 2 });
    expect(api).toHaveBeenLastCalledWith('/gateway/rules/limits/demo', 'PUT', {
      total: 2,
    });
    await saveRule('blacklist', 'edit', row, { id: 'demo' });
    expect(api).toHaveBeenLastCalledWith('/gateway/rules/blacklist', 'POST', {
      id: 'demo',
    });
    expect(() => saveRule('route', 'delete', { ...row, dynamic: false }, {})).toThrow('只读');
  });
});
