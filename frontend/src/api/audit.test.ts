import { mount, flushPromises } from '@vue/test-utils';
import { afterEach, describe, it, expect, vi } from 'vitest';
import { authorized } from '../auth/session';
import { navigation } from '../auth/access';
import Audit from '../views/Audit.vue';
import { auditPage } from './audit';

vi.mock('../auth/session', () => ({ authorized: vi.fn() }));
const api = vi.mocked(authorized);
const item = {
  id: '2030040050060070080',
  module: '菜单管理',
  description: '修改菜单',
  status: false,
  createName: '测试用户',
  response: 'private-field',
  token: 'private-field',
  request: 'private-field',
};
const page = { records: [item], total: 25 };
afterEach(() => {
  vi.useRealTimers();
  vi.resetAllMocks();
});
describe('审计查询', () => {
  it('两项菜单按各自权限展示', () => {
    const nodes = ['login', 'opt'].map((kind) => ({
      path: `/sys/monitor/${kind}-log`,
      component: `/et/system/log/${kind}-log`,
    }));
    expect(navigation(nodes, [])).toEqual([]);
    expect(navigation(nodes, ['monitor:log:opt'])).toEqual([
      { path: '/sys/monitor/opt-log', title: '操作日志' },
    ]);
    expect(navigation(nodes, ['monitor:log:login'])).toHaveLength(1);
  });
  it('登录日志只发送匹配的查询参数，保留编号精度，丢弃原始报文', async () => {
    api.mockResolvedValue(page);
    const result = await auditPage(
      'login',
      {
        current: 1,
        size: 10,
        principal: 'A&B',
        nickname: ' 名称 ',
        platform: 'Mac',
        httpMethod: 'GET',
        status: 'false',
      },
      new AbortController().signal,
    );
    const url = new URL(api.mock.calls[0]![0], 'http://localhost');
    expect(url.pathname).toBe('/login_logs');
    expect(Object.fromEntries(url.searchParams)).toEqual({
      current: '1',
      size: '10',
      principal: 'A&B',
      nickname: '名称',
      platform: 'Mac',
    });
    expect(result.records[0]?.id).toBe(item.id);
    expect(JSON.stringify(result)).not.toContain('private-field');
  });
  it('登录日志将账号、登录人、来源 IP 和地区分列显示', async () => {
    const record = {
      ...item,
      principal: 'admin',
      ip: '192.0.2.1',
      location: '0|0|0|内网IP|内网IP',
    };
    api.mockResolvedValue({ records: [record], total: 1 });
    const wrapper = mount(Audit, { props: { kind: 'login' } });
    await flushPromises();
    expect(wrapper.findAll('th').map((cell) => cell.text())).toEqual([
      '账号',
      '登录人',
      '来源 IP',
      '地区',
      '登录时间',
      '平台',
      '操作',
    ]);
    expect(wrapper.findAll('tbody td').map((cell) => cell.text())).toEqual([
      record.principal,
      record.createName,
      record.ip,
      record.location,
      '—',
      '—',
      '详情',
    ]);
    await wrapper.get('button.link').trigger('click');
    expect(wrapper.get('dialog').text()).toContain(record.location);
    wrapper.unmount();
  });
  it('登录日志展开后可组合查询账号和登录人', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    api.mockResolvedValue(page);
    const view = mount(Audit, { props: { kind: 'login' } });
    await flushPromises();
    expect(view.get('.audit-filters').text()).not.toMatch(/查询|重置/);
    const toggle = view.get('button[aria-expanded][aria-label="搜索"]');
    expect(toggle.attributes('aria-expanded')).toBe('false');
    await toggle.trigger('click');
    await view.get('input[aria-label="账号"]').setValue('alice');
    const nickname = view.get('input[aria-label="登录人"]');
    await nickname.setValue('Alice');
    await vi.advanceTimersByTimeAsync(299);
    expect(api).toHaveBeenCalledOnce();
    await vi.advanceTimersByTimeAsync(1);
    await flushPromises();
    expect(api.mock.lastCall?.[0]).toBe(
      '/login_logs?current=1&size=10&principal=alice&nickname=Alice',
    );
    await view.get('[aria-label="下一页"]').trigger('click');
    await flushPromises();
    const platform = view.get('[aria-label="操作平台"]');
    await platform.trigger('click');
    await platform.trigger('keydown', { key: 'End' });
    await platform.trigger('keydown', { key: 'Enter' });
    await flushPromises();
    expect(api.mock.lastCall?.[0]).toBe(
      '/login_logs?current=1&size=10&platform=Java&principal=alice&nickname=Alice',
    );
    await view.get('button[aria-label="清除搜索"]').trigger('click');
    await flushPromises();
    expect(api.mock.lastCall?.[0]).toBe('/login_logs?current=1&size=10&platform=Java');
    await platform.trigger('click');
    await platform.trigger('keydown', { key: 'Home' });
    await platform.trigger('keydown', { key: 'Enter' });
    await flushPromises();
    expect(api.mock.lastCall?.[0]).toBe('/login_logs?current=1&size=10');
    view.unmount();
  });
  it('操作日志选择后立即查询，翻页沿用条件，详情只读', async () => {
    api.mockResolvedValue(page);
    const wrapper = mount(Audit, { props: { kind: 'opt' } });
    await flushPromises();
    expect(wrapper.findAll('tbody td').map((cell) => cell.text())).toEqual([
      item.description,
      item.createName,
      item.module,
      '—',
      '—',
      '异常',
      '详情',
    ]);
    expect(wrapper.get('.audit-filters').text()).not.toMatch(/查询|重置/);
    async function choose(label: string, key: 'Home' | 'End') {
      const select = wrapper.get(`[aria-label="${label}"]`);
      await select.trigger('click');
      await select.trigger('keydown', { key });
      await select.trigger('keydown', { key: 'Enter' });
      await flushPromises();
    }
    await choose('操作状态', 'End');
    await flushPromises();
    expect(api.mock.lastCall?.[0]).toBe('/opt-logs?current=1&size=10&status=false');
    await wrapper.get('[aria-label="下一页"]').trigger('click');
    await flushPromises();
    expect(api.mock.lastCall?.[0]).toContain('current=2&size=10&status=false');
    await choose('请求方法', 'End');
    expect(api.mock.lastCall?.[0]).toBe(
      '/opt-logs?current=1&size=10&httpMethod=PATCH&status=false',
    );
    await choose('操作平台', 'End');
    expect(api.mock.lastCall?.[0]).toBe(
      '/opt-logs?current=1&size=10&platform=Java&httpMethod=PATCH&status=false',
    );
    await choose('请求方法', 'Home');
    await choose('操作平台', 'Home');
    expect(api.mock.lastCall?.[0]).toBe('/opt-logs?current=1&size=10&status=false');
    const size = wrapper.get('[aria-label="每页条数"]');
    await size.trigger('click');
    expect(document.querySelector('[role=option][aria-selected=true]')?.textContent).toBe('10');
    const options = document.querySelectorAll<HTMLElement>('[role=option]');
    expect(Array.from(options, (o) => o.textContent)).toEqual(['10', '20', '50']);
    options[1].click();
    await flushPromises();
    expect(api.mock.lastCall?.[0]).toContain('current=1&size=20&status=false');
    await wrapper.get('button.link').trigger('click');
    expect(wrapper.get('dialog').text()).toContain('修改菜单');
    expect(wrapper.text()).not.toContain('private-field');
    wrapper.unmount();
  });
  it('迟到的查询不会覆盖刷新结果', async () => {
    let resolve!: (value: unknown) => void;
    api
      .mockImplementationOnce(
        () =>
          new Promise((resolvePage) => {
            resolve = resolvePage;
          }),
      )
      .mockResolvedValue(page);
    const wrapper = mount(Audit, { props: { kind: 'opt' } });
    const method = wrapper.get('[aria-label="请求方法"]');
    await method.trigger('click');
    await method.trigger('keydown', { key: 'End' });
    await method.trigger('keydown', { key: 'Enter' });
    await flushPromises();
    resolve({ records: [], total: 0 });
    await flushPromises();
    expect(wrapper.text()).toContain('修改菜单');
    wrapper.unmount();
  });
  it.each(['login', 'opt'] as const)('保留 %s 的表格和页码直至新查询完成', async (kind) => {
    let finish!: (value: unknown) => void;
    api.mockResolvedValueOnce(page).mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    );
    const view = mount(Audit, { props: { kind } });
    await flushPromises();
    const table = view.get('table').element;
    const footer = view.get('.pagination').element;
    await view.get('[aria-label="下一页"]').trigger('click');
    expect(view.get('.user-list').attributes('aria-busy')).toBe('true');
    expect(view.get('table').element).toBe(table);
    expect(view.get('.pagination').element).toBe(footer);
    expect(view.get('.pagination').text()).toContain('1 / 3');
    finish({ ...page, records: [{ ...item, principal: '更新的账号', description: '更新的日志' }] });
    await flushPromises();
    expect(view.get('table').element).toBe(table);
    expect(view.get('.pagination').text()).toContain('2 / 3');
    expect(view.get('tbody').text()).toContain(kind === 'login' ? '更新的账号' : '更新的日志');
    view.unmount();
  });
});
