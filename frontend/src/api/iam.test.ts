import type { Resource } from './iam';

import { flushPromises, mount } from '@vue/test-utils';

import { afterEach, describe, expect, it, vi } from 'vitest';

import { authorized, can } from '../auth/session';
import RoleDialog from '../views/RoleDialog.vue';
import Roles from '../views/Roles.vue';
import Tenants from '../views/Tenants.vue';
import TreeEditor from '../views/TreeEditor.vue';
import TreeView from '../views/TreeView.vue';
import Users from '../views/Users.vue';
import { iam } from './iam';

vi.mock('../auth/session', () => ({
  authorized: vi.fn(),
  can: vi.fn(() => true),
  initialize: vi.fn(),
  session: { user: { tenantCode: 'local' } },
}));
const role = {
  id: '2133075012812976130',
  code: 'TEAM',
  name: '团队',
  status: true,
  scopeType: 10,
};
const base = { sequence: 1, status: true, parentId: 0 };
const tree: Resource[] = [
  {
    ...base,
    id: 3,
    title: '系统',
    type: 'directory',
    children: [
      {
        ...base,
        parentId: 3,
        id: '30101',
        title: '用户',
        path: '/sys/user',
        type: 'menu',
        children: [
          {
            ...base,
            parentId: '30101',
            id: '2133075012812976131',
            title: '编辑',
            permission: 'sys:user:edit',
            type: 'button',
          },
          {
            ...base,
            parentId: '30101',
            id: 3_010_101,
            title: '新增',
            type: 'button',
          },
        ],
      },
    ],
  },
];
afterEach(() => {
  vi.restoreAllMocks();
  vi.mocked(can).mockReturnValue(true);
});
describe('iAM editors', () => {
  it('submits the two menu checkboxes independently as booleans', async () => {
    const resource = {
      ...tree[0],
      path: '/sys',
      clientId: 'pc-web',
      visible: true,
      keepAlive: false,
    };
    const save = vi.spyOn(iam, 'save').mockResolvedValue(undefined);
    const view = mount(TreeEditor, {
      props: {
        kind: 'resources',
        mode: 'edit',
        row: resource,
        rows: [{ depth: 0, node: resource }],
      },
    });
    const [visible, cache] = view.findAll<HTMLInputElement>('input[type=checkbox]');
    expect([visible.element.checked, cache.element.checked]).toEqual([true, false]);
    await visible.setValue(false);
    await cache.setValue(true);
    await view.get('form').trigger('submit');
    expect(save).toHaveBeenCalledWith(
      'resources',
      resource.id,
      expect.objectContaining({ visible: false, keepAlive: true }),
    );
    await flushPromises();
    view.unmount();
  });
  it.each([
    { kind: 'resources', route: '/resources/trees', records: tree },
    { kind: 'org', route: '/org/trees', records: [{ ...base, id: 1, label: '团队' }] },
  ] as const)(
    'refreshes the $kind tree without replacing its table while loading',
    async ({ kind, route, records }) => {
      let finish!: (value: unknown) => void;
      const request = vi.mocked(authorized);
      request.mockResolvedValueOnce(records).mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            finish = resolve;
          }),
      );
      const view = mount(TreeView, { props: { kind } });
      await flushPromises();
      const table = view.get('table').element;
      await view.get('.toolbar-actions .icon').trigger('click');
      expect(request.mock.lastCall?.[0]).toBe(route);
      expect(view.get('.surface').attributes('aria-busy')).toBe('true');
      expect(view.get('table').element).toBe(table);
      finish([]);
      await flushPromises();
      expect(view.find('table').exists()).toBe(false);
      expect(view.get('.surface').attributes('aria-busy')).toBe('false');
      view.unmount();
      request.mockReset();
    },
  );
  it('toggles the entire menu tree and reflects individual branch changes', async () => {
    vi.spyOn(iam, 'resources').mockResolvedValue(tree);
    const view = mount(TreeView, { props: { kind: 'resources' } });
    await flushPromises();
    expect(view.findAll('.list-toolbar .plain')).toHaveLength(1);
    const toggle = view.get('.list-toolbar .plain');
    expect(toggle.text()).toBe('全部折叠');
    await toggle.trigger('click');
    expect(view.findAll('tbody tr')).toHaveLength(1);
    expect(toggle.text()).toBe('全部展开');
    await toggle.trigger('click');
    expect(view.findAll('tbody tr')).toHaveLength(2);
    expect(toggle.text()).toBe('全部折叠');
    await view.get('[aria-label="折叠系统"]').trigger('click');
    expect(view.findAll('tbody tr')).toHaveLength(1);
    expect(toggle.text()).toBe('全部展开');
    const search = view.get('input[type=search]');
    await search.setValue(' SYS:user:EDIT ');
    expect(view.get('mark').text()).toBe('sys:user:edit');
    expect(toggle.attributes('disabled')).toBeDefined();
    expect(view.findAll('tbody td:first-child').map((cell) => cell.text())).toEqual([
      '系统',
      '用户',
      '编辑',
    ]);
    await search.setValue('/sys/user');
    expect(view.findAll('tbody tr')).toHaveLength(2);
    await search.setValue('');
    expect(view.findAll('tbody tr')).toHaveLength(1);
    expect(toggle.attributes('disabled')).toBeUndefined();
    await toggle.trigger('click');
    expect(view.findAll('tbody tr')).toHaveLength(2);
    view.unmount();
  });
  it('keeps direct permissions separate from child menus and hides read-only actions', async () => {
    const root = tree[0];
    const button: Resource = { ...base, id: 9, parentId: root.id, title: '查看', type: 'button' };
    vi.spyOn(iam, 'resources').mockResolvedValue([
      { ...root, children: [...root.children!, button] },
    ]);
    vi.mocked(can).mockReturnValue(false);
    const view = mount(TreeView, { props: { kind: 'resources' } });
    await flushPromises();
    expect(view.find('.tree-actions').exists()).toBe(false);
    const names = () => view.findAll('tbody td:first-child').map((cell) => cell.text());
    expect(names()).toEqual(['系统', '用户']);
    await view.get('[aria-label="系统的按钮权限，共 1 项"]').trigger('click');
    expect(names()).toEqual(['系统', '查看', '用户']);
    await view.get('[aria-label="折叠系统"]').trigger('click');
    expect(names()).toEqual(['系统', '查看']);
    await view.get('input[type=search]').setValue('编辑');
    expect(names()).toEqual(['系统', '用户', '编辑']);
    await view.get('input[type=search]').setValue('');
    expect(names()).toEqual(['系统', '查看']);
    view.unmount();
  });
  it('copies the full permission and keeps deletion behind a cancellable confirmation', async () => {
    vi.spyOn(iam, 'resources').mockResolvedValue(tree);
    const remove = vi.spyOn(iam, 'remove');
    const copy = vi.spyOn(navigator.clipboard, 'writeText').mockResolvedValue(undefined);
    const view = mount(TreeView, { props: { kind: 'resources' } });
    await flushPromises();
    expect(view.find('[aria-label="用户的更多操作"]').exists()).toBe(false);
    await view.get('[aria-label="用户的按钮权限，共 2 项"]').trigger('click');
    await view.get('[aria-label="复制 sys:user:edit"]').trigger('click');
    expect(copy).toHaveBeenCalledWith('sys:user:edit');
    await view.get('[aria-label="编辑的更多操作"]').trigger('click');
    await flushPromises();
    document.querySelector<HTMLButtonElement>('.tree-more [role=menuitem]')!.click();
    await flushPromises();
    expect(view.get('dialog').text()).toContain('确认删除「编辑」');
    await view.get('button[aria-label=关闭]').trigger('click');
    expect(remove).not.toHaveBeenCalled();
    expect(view.findAll('tbody tr')).toHaveLength(4);
    view.unmount();
  });
  it('disables the tree toggle when there are no child organizations', async () => {
    vi.spyOn(iam, 'orgs').mockResolvedValue([{ ...base, id: 1, label: '团队' }]);
    const view = mount(TreeView, { props: { kind: 'org' } });
    await flushPromises();
    expect(view.get('.list-toolbar .plain').attributes('disabled')).toBeDefined();
    expect(
      view
        .findAll('tbody td')
        .map((cell) => cell.text())
        .slice(0, 3),
    ).toEqual(['团队', '—', '1']);
    expect(view.find('[aria-label="团队的更多操作"]').exists()).toBe(false);
    view.unmount();
  });
  it('finds a phone below collapsed organizations without changing the collapsed state', async () => {
    vi.spyOn(iam, 'orgs').mockResolvedValue([
      {
        ...base,
        id: 1,
        label: '集团',
        children: [
          { ...base, id: 2, parentId: 1, label: '研发', tel: '010-1234', sequence: 0 },
          { ...base, id: 3, parentId: 1, label: '运营' },
        ],
      },
    ]);
    const view = mount(TreeView, { props: { kind: 'org' } });
    await flushPromises();
    await view.get('[aria-label="折叠集团"]').trigger('click');
    const search = view.get('input[type=search]');
    await search.setValue('1234');
    expect(view.findAll('tbody td:first-child').map((cell) => cell.text())).toEqual([
      '集团',
      '研发',
    ]);
    expect(view.get('mark').text()).toBe('1234');
    expect(view.get('tbody tr:last-child td:nth-child(3)').text()).toBe('0');
    await search.setValue('');
    expect(view.findAll('tbody tr')).toHaveLength(1);
    view.unmount();
  });
  it('unchecks a single button without cascading or rounding resource IDs', async () => {
    vi.spyOn(iam, 'resources').mockResolvedValue(tree);
    vi.spyOn(iam, 'grants').mockResolvedValue({
      menuIdList: [3, 30_101],
      buttonIdList: ['2133075012812976131', 3_010_101],
    });
    const submit = vi.spyOn(iam, 'setGrants').mockResolvedValue(null);
    const dialog = mount(RoleDialog, { props: { role, action: 'grants' } });
    await flushPromises();
    const items = dialog.findAll<HTMLInputElement>('input[type=checkbox]');
    expect(items.map((item) => item.element.checked)).toEqual([true, true, true, true]);
    await items[3].setValue(false);
    await dialog.get('form').trigger('submit');
    expect(submit).toHaveBeenCalledWith(role.id, ['3', '30101', '2133075012812976131']);
    dialog.unmount();
  });
  it('blocks replacement when any previous grant is outside the visible tree', async () => {
    vi.spyOn(iam, 'resources').mockResolvedValue(tree);
    vi.spyOn(iam, 'grants').mockResolvedValue({
      menuIdList: [3, 99],
      buttonIdList: [],
    });
    const submit = vi.spyOn(iam, 'setGrants');
    const dialog = mount(RoleDialog, { props: { role, action: 'grants' } });
    await flushPromises();
    expect(dialog.get('[role=alert]').text()).toContain('超出当前可见范围');
    await dialog.get('form').trigger('submit');
    expect(submit).not.toHaveBeenCalled();
    dialog.unmount();
  });
  it('keeps existing members while filtering and supports removing the last member', async () => {
    vi.spyOn(iam, 'members').mockResolvedValue({
      originTargetKeys: [42],
      userRoleDetails: [{ id: '42', username: 'alice', nickname: 'Alice' }],
    });
    const submit = vi.spyOn(iam, 'setMembers').mockResolvedValue(null);
    const dialog = mount(RoleDialog, { props: { role, action: 'members' } });
    await flushPromises();
    await dialog.get('input[type=search]').setValue('bob');
    expect(dialog.text()).toContain('已选 1 项');
    await dialog.get('input[type=search]').setValue('');
    await dialog.get('input[type=checkbox]').setValue(false);
    await dialog.get('form').trigger('submit');
    expect(submit).toHaveBeenCalledWith(role.id, []);
    dialog.unmount();
  });
  it.each([
    { path: '/tenants/page', component: Tenants, enabled: 1, disabled: 0 },
    { path: '/roles/page', component: Roles, enabled: true, disabled: false },
  ])('sends the expected status type to $path', async ({ component, path, enabled, disabled }) => {
    const request = vi.mocked(authorized).mockResolvedValue({ total: 0, records: [] });
    const view = mount(component);
    await flushPromises();
    const [all, on, off] = view.findAll('.segments button');
    for (const [button, status] of [
      [on, enabled],
      [off, disabled],
      [all, undefined],
    ] as const) {
      await button.trigger('click');
      await flushPromises();
      const [url, method, body] = request.mock.lastCall!;
      expect([url, method]).toEqual([path, 'POST']);
      expect(body).toEqual({ current: 1, size: 10, status });
    }
    view.unmount();
  });
  it.each([Users, Tenants, Roles])(
    'keeps the list and pagination mounted while filters load',
    async (component) => {
      const record = {
        ...role,
        username: 'example',
        nickname: '示例用户',
        orgName: '示例机构',
        type: 1,
      };
      const first = { total: 11, records: [record] };
      const second = { total: 11, records: [{ ...record, id: '2' }] };
      const empty = { total: 0, records: [] };
      const request = vi.mocked(authorized);
      const complete: ((page: typeof first) => void)[] = [];
      request.mockImplementation((path) => {
        if (path === '/org/trees') return Promise.resolve([]) as ReturnType<typeof authorized>;
        return new Promise((resolve) => complete.push(resolve));
      });
      const view = mount(component);
      expect(view.find('table').exists()).toBe(false);
      complete[0](first);
      await flushPromises();
      await view.get('button[aria-label="下一页"]').trigger('click');
      complete[1](second);
      await flushPromises();

      const table = view.get('table').element;
      const pagination = view.get('.pagination').element;
      const [all, on, off] = view.findAll('.segments button');
      await on.trigger('click');
      expect(view.get('.user-list').attributes('aria-busy')).toBe('true');
      expect(view.get('table').element).toBe(table);
      expect(view.get('.pagination').element).toBe(pagination);
      expect(view.get('.pagination').text()).toContain('2 / 2');

      const superseded = request.mock.lastCall?.[3];
      await off.trigger('click');
      expect(superseded?.aborted).toBe(true);
      complete[3](empty);
      await flushPromises();
      expect(view.get('.user-list').text()).toContain('匹配');
      complete[2](first);
      await flushPromises();
      expect(view.find('table').exists()).toBe(false);

      const previous = view.get('.user-list [role=status]').text();
      await all.trigger('click');
      expect(view.get('.user-list [role=status]').text()).toBe(previous);
      complete[4](first);
      await flushPromises();
      expect(view.get('.pagination').text()).toContain('1 / 2');
      view.unmount();
      request.mockReset();
    },
  );
  it('keeps numeric tenant filters, cancels with Escape and clears back to all types', async () => {
    const load = vi.spyOn(iam, 'tenants').mockResolvedValue({ total: 0, records: [] });
    const view = mount(Tenants);
    await flushPromises();
    const type = view.get('.list-toolbar > [role=combobox]');
    await type.trigger('click');
    await type.trigger('keydown', { key: 'ArrowDown' });
    await type.trigger('keydown', { key: 'Escape' });
    expect(type.attributes('aria-expanded')).toBe('false');
    expect(load).toHaveBeenCalledTimes(1);
    await type.trigger('click');
    await type.trigger('keydown', { key: 'ArrowDown' });
    await type.trigger('keydown', { key: 'Enter' });
    await flushPromises();
    expect(load.mock.lastCall?.[0].type).toBe(0);
    await type.trigger('keydown', { key: 'Home' });
    await type.trigger('keydown', { key: 'Enter' });
    await flushPromises();
    expect(load.mock.lastCall?.[0].type).toBeUndefined();
    expect(load).toHaveBeenCalledTimes(3);
    view.unmount();
  });
  it('keeps tenant refresh and creation independent of search submission', async () => {
    const load = vi.spyOn(iam, 'tenants').mockResolvedValue({
      total: 0,
      records: [],
    });
    const view = mount(Tenants);
    await flushPromises();
    const toolbar = view.get('.list-toolbar');
    await toolbar.get('input[type=search]').setValue('团队');
    await toolbar.get('form').trigger('submit');
    await flushPromises();
    expect(load.mock.calls[1]?.[0]).toMatchObject({ name: '团队' });
    await toolbar.get('.toolbar-actions .icon').trigger('click');
    await flushPromises();
    expect(load).toHaveBeenCalledTimes(3);
    await toolbar.get('.toolbar-actions .primary').trigger('click');
    await flushPromises();
    expect(view.find('dialog form').exists()).toBe(true);
    expect(load).toHaveBeenCalledTimes(3);
    view.unmount();
  });
  it('checks tenant state before submitting, including after a lost reply', async () => {
    vi.spyOn(iam, 'tenants').mockResolvedValue({
      total: 1,
      records: [{ ...role, type: 1, contactPerson: 'Test', contactPhone: '123' }],
    });
    vi.spyOn(iam, 'status')
      .mockResolvedValueOnce({
        admins: 0,
        grants: 0,
        roles: 0,
        roots: 0,
        users: 0,
      })
      .mockResolvedValue({
        admins: 1,
        grants: 10,
        roles: 1,
        roots: 1,
        users: 1,
      });
    const init = vi.spyOn(iam, 'init').mockRejectedValue(new Error('timeout'));
    const view = mount(Tenants);
    await flushPromises();
    const open = () => {
      const button = view.findAll('button').find((item) => item.text() === '初始化');
      if (!button) throw new Error('缺少初始化入口');
      return button.trigger('click');
    };
    await open();
    await flushPromises();
    await view.get('dialog form').trigger('submit');
    await flushPromises();
    expect(view.get('[role=alert]').text()).toContain('未确认');
    await view.get('dialog form').trigger('submit');
    await view.get('button[aria-label=关闭]').trigger('click');
    await open();
    await flushPromises();
    expect(view.text()).toContain('不能重复初始化');
    await view.get('dialog form').trigger('submit');
    expect(init).toHaveBeenCalledTimes(1);
    view.unmount();
  });
});
