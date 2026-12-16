<script setup lang="ts">
import SelectMenu from './SelectMenu.vue';
import { t } from '../i18n';
import type { Id, Page, User } from '../api/users';

import Pagination from './Pagination.vue';
import { computed, onMounted, onUnmounted, ref } from 'vue';

import { Plus, RefreshCw, Search } from 'lucide-vue-next';

import { errorText } from '../api/http';
import { flatten, users } from '../api/users';
import { can } from '../auth/session';
import UserDialog from './UserDialog.vue';

const statuses = computed(() => [t('common.all'), t('common.enabled'), t('common.disabled')]);
const state = ref(0);
const field = ref<'email' | 'mobile' | 'nickname' | 'username'>('username');
const keyword = ref('');
const org = ref<Id | undefined>();
const options = ref<ReturnType<typeof flatten>>([]);
const orgError = ref('');
const page = ref<Page & { filtered: boolean }>();
const pending = ref(false);
const problem = ref('');
const message = ref('');
const size = ref(10);
const dialog = ref<{
  action: 'add' | 'detail' | 'edit' | 'remove' | 'reset';
  user?: User;
}>();
let controller: AbortController | undefined;
let requestedPage = 1;

async function organizations() {
  orgError.value = '';
  try {
    options.value = flatten(await users.orgs());
  } catch (error) {
    orgError.value = errorText(error);
  }
}

function filterStatus(index: number) {
  state.value = index;
  void refresh();
}

async function refresh(number = 1) {
  controller?.abort();
  controller = new AbortController();
  const { signal } = controller;
  problem.value = '';
  pending.value = true;
  requestedPage = number;
  const requestSize = size.value;
  const search = keyword.value.trim();
  const filtered = !!search || state.value !== 0 || org.value != null;
  try {
    const result = await users.page(
      {
        current: number,
        size: requestSize,
        orgId: org.value,
        status: state.value ? state.value === 1 : undefined,
        [field.value]: search || undefined,
      },
      signal,
    );
    if (signal.aborted) return;
    if (!Array.isArray(result?.records) || !Number.isFinite(Number(result.total)))
      throw new Error(t('errors.users'));
    const last = Math.max(1, Math.ceil(Number(result.total) / requestSize));
    if (number > last) {
      await refresh(last);
      return;
    }
    page.value = { ...result, current: number, size: requestSize, filtered };
  } catch (error) {
    if (!signal.aborted) problem.value = errorText(error);
  } finally {
    if (!signal.aborted) pending.value = false;
  }
}

function saved(text: string) {
  dialog.value = undefined;
  message.value = text;
  void refresh(requestedPage);
}

onMounted(() => {
  void organizations();
  void refresh();
});
onUnmounted(() => controller?.abort());
</script>

<template>
  <h1>{{ t('nav.users') }}</h1>
  <section class="grid min-w-0 grid-cols-1 gap-3">
    <div class="list-toolbar">
      <div class="segments">
        <button
          v-for="(label, i) in statuses"
          :key="label"
          :aria-pressed="state === i"
          @click="filterStatus(i)"
        >
          {{ label }}
        </button>
      </div>
      <SelectMenu
        v-model="org"
        :aria-label="t('users.organization')"
        @change="refresh()"
        :options="[
          { value: undefined, label: t('users.allOrgs') },
          ...options.map((o) => ({ value: o.id, label: o.label })),
        ]"
      />
      <form class="filters" @submit.prevent="refresh()">
        <div class="search">
          <SelectMenu
            v-model="field"
            :aria-label="t('common.searchField')"
            @change="refresh()"
            :options="
              [
                { value: 'username', label: t('systemAdmin.colUsername') },
                { value: 'nickname', label: t('systemAdmin.colNickName') },
                { value: 'mobile', label: t('login.phone') },
                { value: 'email', label: t('systemAdmin.colEmail') },
              ] as const
            "
          />
          <input
            v-model="keyword"
            type="search"
            :placeholder="t('systemAdmin.userSearchAria')"
            :aria-label="t('systemAdmin.userSearchAria')"
            @search="!keyword && refresh()"
          />
          <button class="icon" :aria-label="t('common.search')"><Search /></button>
        </div>
        <div class="toolbar-actions">
          <button
            type="button"
            class="icon"
            :aria-label="t('users.refresh')"
            :disabled="pending"
            @click="refresh(requestedPage)"
          >
            <RefreshCw :class="{ 'animate-spin': pending }" />
          </button>
          <button
            type="button"
            v-if="can('sys:user:add')"
            class="primary"
            @click="dialog = { action: 'add' }"
          >
            <Plus />
            {{ t('users.add') }}
          </button>
        </div>
      </form>
    </div>
    <p v-if="orgError" role="alert" class="danger">
      {{ t('users.orgError', { message: orgError }) }}
      <button @click="organizations">{{ t('tasks.retry') }}</button>
    </p>
    <p v-if="message" role="status">
      {{ message }}
      <button class="link" @click="message = ''">{{ t('settings.privacyDialogClose') }}</button>
    </p>
    <div class="surface user-list" :aria-busy="pending">
      <div v-if="problem" role="alert" class="p-8 text-center">
        {{ problem }}
        <button class="ml-2" @click="refresh(requestedPage)">{{ t('tasks.retry') }}</button>
      </div>
      <p v-else-if="!page" role="status" class="muted py-14 text-center">
        {{ t('users.loading') }}
      </p>
      <p v-else-if="!page.records.length" role="status" class="muted py-14 text-center">
        {{ page.filtered ? t('users.noResults') : t('systemAdmin.noUsers') }}
      </p>
      <table v-else class="users-table" :aria-label="t('users.list')">
        <thead>
          <tr>
            <th>{{ t('systemAdmin.colUsername') }}</th>
            <th>{{ t('systemAdmin.colNickName') }}</th>
            <th class="w-auto">{{ t('users.organization') }}</th>
            <th class="w-[125px]">{{ t('login.phone') }}</th>
            <th class="w-[94px]">{{ t('systemAdmin.colStatus') }}</th>
            <th class="many-actions">{{ t('systemAdmin.colActions') }}</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="user in page.records" :key="user.id">
            <td class="truncate font-medium" :title="user.username">{{ user.username }}</td>
            <td>
              <button
                v-if="user.nickname"
                class="link name"
                :title="user.nickname"
                @click="dialog = { action: 'detail', user }"
              >
                <span class="muted block truncate font-normal">{{ user.nickname }}</span>
              </button>
              <span v-else class="muted">—</span>
            </td>
            <td :data-label="t('users.organization')">
              {{
                user.orgName ||
                options.find((o) => String(o.id) === String(user.orgId))?.label.trim() ||
                t('users.noOrg')
              }}
            </td>
            <td class="tabular-nums" :data-label="t('login.phone')">{{ user.mobile || '—' }}</td>
            <td>
              <span class="badge" :class="{ active: user.status }">
                {{ user.status ? t('common.enabled') : t('common.disabled') }}
              </span>
            </td>
            <td>
              <div class="actions">
                <button class="link" @click="dialog = { action: 'detail', user }">
                  {{ t('common.details') }}
                </button>
                <button
                  v-if="can('sys:user:edit')"
                  class="link"
                  @click="dialog = { action: 'edit', user }"
                >
                  {{ t('settings.edit') }}
                </button>
                <button
                  v-if="!user.readonly && can('sys:user:reset')"
                  class="link"
                  @click="dialog = { action: 'reset', user }"
                >
                  {{ t('users.reset') }}
                </button>
                <button
                  v-if="!user.readonly && can('sys:user:remove')"
                  class="link danger"
                  @click="dialog = { action: 'remove', user }"
                >
                  {{ t('settings.delete') }}
                </button>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
      <Pagination
        v-if="page?.records.length && !problem"
        :size="page.size"
        :current="page.current"
        :total="Number(page.total)"
        @update:size="size = $event"
        @page="refresh"
      />
    </div>
  </section>
  <UserDialog
    v-if="dialog"
    v-bind="dialog"
    :orgs="options"
    @close="dialog = undefined"
    @saved="saved"
  />
</template>
