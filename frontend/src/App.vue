<script setup lang="ts">
import { t } from './i18n';
import { computed, ref, watch, watchEffect } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  Building2,
  ClipboardList,
  History,
  Gauge,
  ListTree,
  PanelLeft,
  Network,
  Route,
  ShieldBan,
  ShieldCheck,
  Users,
  X,
} from 'lucide-vue-next';

import { errorText } from './api/http';
import { known, landing, pages, usersPath } from './auth/access';
import { initialize, logout, session, signedIn } from './auth/session';
import UserMenu from './views/UserMenu.vue';
import Login from './views/Login.vue';
import Account from './views/Account.vue';

const router = useRouter();
const route = useRoute();
const loginPath = '/auth/login';
const icons: Record<string, typeof Users> = {
  [usersPath]: Users,
  '/sys/org': Network,
  '/system/role': ShieldCheck,
  '/plat/menu': ListTree,
  '/plat/tenant/list': Building2,
  '/dev/gateway/route': Route,
  '/dev/gateway/limit': Gauge,
  '/dev/gateway/blacklist': ShieldBan,
  '/sys/monitor/login-log': History,
  '/sys/monitor/opt-log': ClipboardList,
};
const groups = computed(() => {
  const result = new Map<string, { path: string; title: string }[]>();
  for (const link of session.value?.links ?? []) {
    let group = t('nav.identity');
    if (link.path.startsWith('/dev/gateway/')) group = t('nav.gateway');
    if (link.path.startsWith('/sys/monitor/')) group = t('nav.audit');
    if (!result.has(group)) result.set(group, []);
    result.get(group)?.push(link);
  }
  const order = [t('nav.identity'), t('nav.gateway'), t('nav.audit')];
  return [...result.entries()].sort(([a], [b]) => order.indexOf(a) - order.indexOf(b));
});

const loading = ref(false);
const showLoading = ref(false);
const problem = ref('');
const notice = ref('');
const drawer = ref<HTMLDialogElement>();
function setDrawer(el: unknown) {
  if (el instanceof HTMLDialogElement) drawer.value = el;
}
const forbidden = computed(
  () =>
    route.name === 'forbidden' ||
    (known(route.path) && !session.value?.links.some((link) => link.path === route.path)),
);
watch(loading, (pending, _, onCleanup) => {
  showLoading.value = false;
  if (!pending) return;
  const timer = setTimeout(() => (showLoading.value = true), 400);
  onCleanup(() => clearTimeout(timer));
});

async function load() {
  if (loading.value || !signedIn.value) return;
  loading.value = true;
  problem.value = '';
  notice.value = '';
  try {
    await initialize();
    if (session.value && ['/', loginPath].includes(route.path)) {
      await router.replace(landing(route.query.redirect, session.value.links));
    }
  } catch (error) {
    problem.value = errorText(error);
  } finally {
    loading.value = false;
  }
}

async function exit() {
  notice.value = 'login.signedOut';
  drawer.value?.close();
  try {
    await logout();
  } catch {
    if (!signedIn.value) notice.value = 'login.signOutUnconfirmed';
  }
}

watchEffect(() => {
  const page = pages.find((item) => item.path === route.path);
  const key = !signedIn.value
    ? 'login.title'
    : !session.value
      ? 'nav.console'
      : forbidden.value
        ? 'nav.forbidden'
        : route.name === 'missing'
          ? 'nav.missing'
          : route.path === '/account'
            ? 'settings.profile'
            : (page?.titleKey ?? 'nav.console');
  document.title = t(key) + ' · Aha Platform';
});

watch(signedIn, (value, previous) => {
  if (value) void load();
  else if (previous) {
    if (!notice.value) notice.value = 'login.expired';
    void router.replace({
      path: loginPath,
      query: known(route.path) ? { redirect: route.path } : {},
    });
  }
});

watch(
  () => route.fullPath,
  () => drawer.value?.close(),
);

router.isReady().then(() => {
  if (signedIn.value) void load();
});
</script>

<template>
  <Login v-if="!signedIn" :notice="notice ? t(notice) : notice" @submit="notice = ''" />
  <main v-else-if="!session" class="grid min-h-dvh place-content-center text-center">
    <template v-if="problem">
      <p role="alert">{{ problem }}</p>
      <div class="mt-4 flex justify-center gap-2">
        <button class="primary" @click="load">{{ t('tasks.retry') }}</button>
        <button @click="exit">{{ t('settings.logoutLabel') }}</button>
      </div>
    </template>
    <p v-else-if="showLoading" role="status">{{ t('nav.loading') }}</p>
  </main>
  <div v-else class="flex h-dvh">
    <template v-for="mobile in [false, true]" :key="String(mobile)">
      <component
        :is="mobile ? 'dialog' : 'aside'"
        :ref="setDrawer"
        :class="mobile ? 'drawer' : 'hidden md:block'"
        :aria-label="t('nav.menu')"
        @click.self="mobile && drawer?.close()"
      >
        <div class="sidebar">
          <header class="flex shrink-0 items-center gap-2 px-1 pb-2">
            <span class="grid size-7 shrink-0 place-items-center" aria-hidden="true">
              <span class="brand-mark size-5"></span>
            </span>
            <div class="flex min-w-0 flex-1 items-center gap-1">
              <span class="h-4 w-px shrink-0 rounded-full bg-[var(--border)]" aria-hidden="true" />
              <span class="muted truncate px-2 font-medium">Aha Platform</span>
            </div>
            <button
              v-if="mobile"
              class="icon"
              :aria-label="t('nav.close')"
              @click="drawer?.close()"
            >
              <X />
            </button>
          </header>
          <div class="min-h-0 flex-1 overflow-y-auto">
            <nav class="flex flex-col gap-px pb-2">
              <template v-for="[label, links] in groups" :key="label">
                <p class="muted mb-1 mt-3 px-2.5 text-sm">{{ label }}</p>
                <RouterLink
                  v-for="link in links"
                  :key="link.path"
                  :to="link.path"
                  @click="drawer?.close()"
                >
                  <component :is="icons[link.path]" />
                  <span class="truncate">{{ link.title }}</span>
                </RouterLink>
              </template>
            </nav>
          </div>
          <UserMenu
            :name="session.user.nickname || session.user.username"
            :tenant="session.user.tenantName + ' · ' + session.user.tenantCode"
            @navigate="drawer?.close()"
            @logout="exit"
          />
        </div>
      </component>
    </template>
    <main class="flex min-w-0 flex-1 flex-col">
      <button
        class="icon ml-3 mt-2 shrink-0 md:hidden"
        :aria-label="t('nav.open')"
        @click="drawer?.showModal()"
      >
        <PanelLeft class="size-4" />
      </button>
      <div
        :key="route.path"
        class="min-h-0 flex-1 overflow-y-auto px-4 pb-24 pt-1 md:px-6 md:pb-32 md:pt-2"
      >
        <div class="mx-auto flex w-full min-w-0 max-w-md flex-col gap-6 py-3 md:max-w-4xl">
          <template v-if="forbidden || route.name === 'missing'">
            <h1>{{ forbidden ? t('nav.forbidden') : t('nav.missing') }}</h1>
            <RouterLink to="/account" class="underline">{{ t('nav.profile') }}</RouterLink>
          </template>
          <Account
            v-else-if="route.path === '/account'"
            @password-changed="notice = 'login.changed'"
          />
          <RouterView v-else />
        </div>
      </div>
    </main>
  </div>
</template>
