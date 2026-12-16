<script setup lang="ts" generic="T extends { id: Id; name: string; code: string; status: boolean }">
import SelectMenu from './SelectMenu.vue';
import { numericOptions } from './selectOptions';
import { t } from '../i18n';
import type { Id } from '../api/users';

import Pagination from './Pagination.vue';
import { computed, onMounted, onUnmounted, ref, shallowRef } from 'vue';

import { Plus, RefreshCw, Search } from 'lucide-vue-next';

import { errorText } from '../api/http';

const props = defineProps<{
  add: boolean;
  choices: Record<number, string>;
  column: string;
  filter: 'scopeType' | 'type';

  load: (
    query: {
      code?: string;
      current: number;
      name?: string;
      scopeType?: number;
      size: number;
      status?: boolean;
      type?: number;
    },
    signal: AbortSignal,
  ) => Promise<{ records: T[]; total: number }>;
  title: string;
}>();
defineEmits<{ create: [] }>();
const tenant = props.filter === 'type';
const searchLabel = computed(() =>
  t(
    tenant
      ? field.value === 'code'
        ? 'tenants.searchCode'
        : 'tenants.searchName'
      : 'roles.searchName',
  ),
);
const resultPage = shallowRef<{
  records: T[];
  total: number;
  current: number;
  size: number;
  filtered: boolean;
}>();
const size = ref(10);
const state = ref(0);
const keyword = ref('');
const field = ref('name');
const choice = ref<number>();
const error = ref('');
const message = ref('');
const loading = ref(false);
let controller: AbortController | undefined;
let requestedPage = 1;
async function refresh(page = 1) {
  controller?.abort();
  controller = new AbortController();
  const { signal } = controller;
  loading.value = true;
  error.value = '';
  requestedPage = page;
  const requestSize = size.value;
  const search = keyword.value.trim();
  const filtered = !!search || state.value !== 0 || choice.value !== undefined;
  try {
    const result = await props.load(
      {
        current: page,
        size: requestSize,
        status: state.value ? state.value === 1 : undefined,
        [field.value]: search || undefined,
        [props.filter]: choice.value,
      },
      signal,
    );
    if (signal.aborted) return;
    if (!Array.isArray(result?.records) || !Number.isFinite(Number(result.total)))
      throw new Error(t('errors.page'));
    const total = Number(result.total);
    const last = Math.max(1, Math.ceil(total / requestSize));
    if (page > last) {
      await refresh(last);
      return;
    }
    resultPage.value = {
      records: result.records,
      total,
      current: page,
      size: requestSize,
      filtered,
    };
  } catch (error_) {
    if (!signal.aborted) error.value = errorText(error_);
  } finally {
    if (!signal.aborted) loading.value = false;
  }
}
function saved(text: string) {
  message.value = text;
  void refresh(requestedPage);
}
onMounted(() => refresh());
onUnmounted(() => controller?.abort());
</script>
<template>
  <h1>{{ title }}</h1>
  <section class="grid min-w-0 grid-cols-1 gap-3">
    <div class="list-toolbar">
      <div class="segments">
        <button
          v-for="(name, i) in [t('common.all'), t('common.enabled'), t('common.disabled')]"
          :key="name"
          :aria-pressed="state === i"
          @click="
            state = i;
            refresh();
          "
        >
          {{ name }}
        </button>
      </div>
      <SelectMenu
        v-model="choice"
        :aria-label="column"
        @change="refresh()"
        :options="[
          { value: undefined, label: t(tenant ? 'tenants.allTypes' : 'roles.allScopes') },
          ...numericOptions(choices),
        ]"
      />
      <form class="filters" @submit.prevent="refresh()">
        <div class="search">
          <SelectMenu
            v-if="filter === 'type'"
            v-model="field"
            :aria-label="t('common.searchField')"
            @change="
              keyword = '';
              refresh();
            "
            :options="[
              { value: 'name', label: t('common.name') },
              { value: 'code', label: t('common.code') },
            ]"
          />
          <input
            v-model="keyword"
            type="search"
            :aria-label="searchLabel"
            :placeholder="searchLabel"
            @search="!keyword && refresh()"
          />
          <button class="icon" :aria-label="t('common.search')"><Search /></button>
        </div>
        <div class="toolbar-actions">
          <button
            type="button"
            class="icon"
            :aria-label="t('common.refresh', { page: title })"
            :disabled="loading"
            @click="refresh(requestedPage)"
          >
            <RefreshCw :class="{ 'animate-spin': loading }" />
          </button>
          <button type="button" v-if="add" class="primary" @click="$emit('create')">
            <Plus />
            {{ t(tenant ? 'tenants.add' : 'roles.add') }}
          </button>
        </div>
      </form>
    </div>
    <p v-if="message" class="muted" role="status">{{ message }}</p>
    <div class="surface user-list" :aria-busy="loading">
      <div v-if="error" role="alert" class="p-6 text-center">
        {{ error }}
        <button @click="refresh(requestedPage)">{{ t('tasks.retry') }}</button>
      </div>
      <p
        v-else-if="!resultPage || !resultPage.records.length"
        class="muted py-14 text-center"
        role="status"
      >
        {{
          !resultPage
            ? t('systemAdmin.loading')
            : resultPage.filtered
              ? t('common.noResults')
              : t(tenant ? 'tenants.emptyList' : 'roles.emptyList')
        }}
      </p>
      <template v-else>
        <table :aria-label="t(tenant ? 'tenants.list' : 'roles.list')">
          <thead>
            <tr>
              <th>{{ t(tenant ? 'tenants.name' : 'roles.name') }}</th>
              <th>{{ t('common.code') }}</th>
              <th>{{ column }}</th>
              <th>{{ t('systemAdmin.colStatus') }}</th>
              <th :class="tenant ? 'w-36 few-actions' : 'many-actions'">
                {{ t('systemAdmin.colActions') }}
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in resultPage.records" :key="row.id">
              <td class="font-medium">{{ row.name }}</td>
              <td :data-label="t('common.code')">{{ row.code }}</td>
              <td :data-label="column"><slot name="info" :row="row"></slot></td>
              <td>
                <span class="badge" :class="{ active: row.status }">
                  {{ row.status ? t('common.enabled') : t('common.disabled') }}
                </span>
              </td>
              <td>
                <div class="actions">
                  <slot name="actions" :row="row"></slot>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
        <Pagination
          :size="resultPage.size"
          :current="resultPage.current"
          :total="resultPage.total"
          @update:size="size = $event"
          @page="refresh"
        />
      </template>
    </div>
  </section>
  <slot name="dialog" :saved="saved"></slot>
</template>
