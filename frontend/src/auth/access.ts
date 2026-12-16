import { t, locale } from '../i18n';
export type MenuNode = {
  children?: MenuNode[];
  component?: string;
  meta?: { hideInMenu?: boolean };
  path: string;
  status?: boolean;
  title?: string;
  visible?: boolean;
};

// Only explicitly registered, migrated views can be loaded by this entry.
export const usersPath = '/sys/user';
export const pages = [
  {
    path: usersPath,
    code: 'sys:user:page',
    view: '/et/system/user/index',
    titleKey: 'nav.users',
    component: () => import('../views/Users.vue'),
  },
  {
    path: '/sys/org',
    code: 'sys:org:page',
    view: '/et/system/org/index',
    titleKey: 'nav.organizations',
    component: () => import('../views/Organizations.vue'),
  },
  {
    path: '/system/role',
    code: 'sys:role:page',
    view: '/et/system/auth/role/index',
    titleKey: 'nav.roles',
    component: () => import('../views/Roles.vue'),
  },
  {
    path: '/plat/menu',
    code: 'sys:menu:page',
    view: '/et/platform/security/menu/index',
    titleKey: 'nav.resources',
    component: () => import('../views/Resources.vue'),
  },
  {
    path: '/plat/tenant/list',
    code: 'tenant:list',
    view: '/et/platform/tenant/index',
    titleKey: 'nav.tenants',
    component: () => import('../views/Tenants.vue'),
  },
  ...(['route', 'limit', 'blacklist'] as const).map((kind) => ({
    path: `/dev/gateway/${kind}`,
    code: `dev:gateway:${kind}`,
    view: `/et/develop/gateway/${kind}/index`,
    titleKey: { route: 'nav.routes', limit: 'nav.limits', blacklist: 'nav.blacklist' }[kind],
    component: () => import('../views/Gateway.vue'),
    props: { kind },
  })),
  ...(['login', 'opt'] as const).map((kind) => ({
    path: `/sys/monitor/${kind}-log`,
    code: `monitor:log:${kind}`,
    view: `/et/system/log/${kind}-log`,
    titleKey: kind === 'login' ? 'nav.logins' : 'nav.operations',
    component: () => import('../views/Audit.vue'),
    props: { kind },
  })),
];
export function known(path: string) {
  return pages.some((page) => page.path === path);
}
export type Link = { path: string; title: string };
export function navigation(nodes: MenuNode[], codes: string[]): Link[] {
  const links = new Map<string, Link>();
  function visit(nodes: MenuNode[]) {
    for (const node of nodes) {
      if (node.status === false || node.visible === false || node.meta?.hideInMenu) continue;
      const page = pages.find((item) => item.path === node.path);
      if (page && node.component === page.view && codes.includes(page.code)) {
        links.set(node.path, {
          path: node.path,
          get title() {
            return locale.value === 'zh-CN' && node.title ? node.title : t(page.titleKey);
          },
        });
      } else if (page && node.component !== page.view) {
        console.warn(t('errors.menu'), page.path);
      }
      if (node.children) visit(node.children);
    }
  }
  visit(nodes);
  return [...links.values()];
}

export function landing(target: unknown, links: Link[]) {
  if (
    target === '/account' ||
    (typeof target === 'string' && links.some((link) => link.path === target))
  )
    return target;
  return links[0]?.path ?? '/account';
}
