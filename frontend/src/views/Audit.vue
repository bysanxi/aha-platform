<script setup lang="ts">
import SelectMenu from './SelectMenu.vue';
import { textOptions } from './selectOptions';
import { t } from '../i18n';
import type { AuditKind, AuditRow } from '../api/audit';
import { computed, onMounted, onUnmounted, reactive, ref, shallowRef } from 'vue';
import { RefreshCw, Search } from 'lucide-vue-next';
import { auditPage, displayTime } from '../api/audit';
import { errorText } from '../api/http';
import Editor from './Editor.vue';
import Pagination from './Pagination.vue';

const props = defineProps<{ kind: AuditKind }>();
const login = props.kind === 'login';
const title = computed(() => (login ? t('nav.logins') : t('nav.operations')));
const columns = computed(() =>
  login
    ? ([
        { field: 'principal', label: t('systemAdmin.colUsername'), width: 'w-auto' },
        { field: 'createName', label: t('audit.loginName'), width: 'w-auto' },
        { field: 'ip', label: t('audit.source'), width: 'w-36' },
        { field: 'location', label: t('audit.location'), width: 'w-40' },
      ] as const)
    : ([
        { field: 'description', label: t('audit.action'), width: 'w-auto' },
        { field: 'createName', label: t('audit.operator'), width: 'w-28' },
        { field: 'module', label: t('audit.module'), width: 'w-32' },
        { field: 'httpMethod', label: t('gateway.method'), width: 'w-32' },
      ] as const),
);
const empty = { platform: '', principal: '', nickname: '', httpMethod: '', status: '' };
const filter = reactive({ ...empty });
const applied = shallowRef({ ...empty });
const size = ref(10);
const loading = ref(true);
const error = ref('');
const resultPage = shallowRef<{
  records: AuditRow[];
  total: number;
  current: number;
  size: number;
  filtered: boolean;
}>();
const selected = shallowRef<AuditRow>();
const details = computed(() => {
  const r = selected.value;
  if (!r) return {};
  return {
    ...(login
      ? {
          [t('systemAdmin.colUsername')]: r.principal,
          [t('audit.loginName')]: r.createName,
          [t('audit.loginTime')]: displayTime(r.createTime),
          [t('audit.loginType')]: r.loginType,
          [t('audit.client')]: r.clientId,
        }
      : {
          [t('audit.operator')]: r.createName,
          [t('audit.module')]: r.module,
          [t('audit.action')]: r.description,
          [t('gateway.method')]: r.httpMethod,
          [t('systemAdmin.colStatus')]: statusText(r),
          [t('audit.start')]: displayTime(r.startTime),
          [t('audit.end')]: displayTime(r.endTime),
          [t('audit.duration')]: r.duration == null ? undefined : `${r.duration} ms`,
        }),
    [t('audit.source')]: r.ip,
    [t('audit.location')]: r.location,
    [t('audit.platform')]: r.platform,
    [t('audit.os')]: r.os,
    [t('audit.browser')]: r.browser,
    [t('audit.id')]: r.id,
  };
});
function statusText(row: AuditRow) {
  if (row.status == null) return t('common.unknown');
  return row.status ? t('audit.success') : t('audit.failure');
}
let controller: AbortController | undefined;
let requestedPage = 1;
async function refresh(page: number) {
  controller?.abort();
  controller = new AbortController();
  const { signal } = controller;
  loading.value = true;
  error.value = '';
  requestedPage = page;
  const query = { ...applied.value, current: page, size: size.value };
  const filtered = Object.values(applied.value).some((value) => value.trim());
  try {
    const result = await auditPage(props.kind, query, signal);
    if (signal.aborted) return;
    const pages = Math.max(1, Math.ceil(result.total / query.size));
    if (page > pages) return await refresh(pages);
    resultPage.value = { ...result, current: page, size: query.size, filtered };
  } catch (e) {
    if (!signal.aborted) error.value = errorText(e);
  } finally {
    if (!signal.aborted) loading.value = false;
  }
}
function search(reset = false) {
  if (reset) Object.assign(filter, empty);
  applied.value = { ...filter };
  void refresh(1);
}
onMounted(() => refresh(1));
onUnmounted(() => controller?.abort());
</script>
<template>
  <h1>{{ title }}</h1>
  <section class="grid min-w-0 grid-cols-1 gap-3">
    <form class="audit-filters" @submit.prevent="search()">
      <div v-if="login" class="audit-inputs">
        <input
          v-model="filter.principal"
          class="w-32 grow"
          type="search"
          :aria-label="t('systemAdmin.colUsername')"
          :placeholder="t('systemAdmin.colUsername')"
        />
        <input
          v-model="filter.nickname"
          class="w-32 grow"
          type="search"
          :aria-label="t('audit.loginName')"
          :placeholder="t('audit.loginName')"
        />
      </div>
      <template v-else>
        <SelectMenu
          v-model="filter.httpMethod"
          :aria-label="t('gateway.method')"
          :options="[
            { value: '', label: t('gateway.allMethods') },
            ...textOptions(['GET', 'POST', 'PUT', 'DELETE', 'PATCH']),
          ]"
        />
        <SelectMenu
          v-model="filter.status"
          :aria-label="t('audit.status')"
          :options="[
            { value: '', label: t('audit.allStatuses') },
            { value: 'true', label: t('audit.success') },
            { value: 'false', label: t('audit.failure') },
          ]"
        />
      </template>
      <SelectMenu
        v-model="filter.platform"
        :aria-label="t('audit.platformFilter')"
        :options="[
          { value: '', label: t('audit.allPlatforms') },
          ...textOptions(['Windows', 'Mac', 'Linux', 'Android', 'iPhone', 'Java']),
        ]"
      />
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
        <button type="submit" class="primary">
          <Search />
          {{ t('systemAdmin.search') }}
        </button>
        <button type="button" @click="search(true)">{{ t('common.reset') }}</button>
      </div>
    </form>
    <div class="surface user-list" :aria-busy="loading">
      <div v-if="error" role="alert" class="p-6 text-center">
        {{ error }}
        <button @click="refresh(requestedPage)">{{ t('tasks.retry') }}</button>
      </div>
      <p
        v-else-if="!resultPage || !resultPage.records.length"
        role="status"
        class="muted py-14 text-center"
      >
        {{
          !resultPage
            ? t('systemAdmin.loading')
            : resultPage.filtered
              ? t('audit.noResults')
              : t('common.empty', { page: title })
        }}
      </p>
      <template v-else>
        <div class="overflow-x-auto">
          <table class="audit-list" :aria-label="title">
            <thead>
              <tr>
                <th v-for="column in columns" :key="column.field" :class="column.width">
                  {{ column.label }}
                </th>
                <th class="w-44">{{ login ? t('audit.loginTime') : t('audit.time') }}</th>
                <th class="w-24">{{ login ? t('audit.platform') : t('systemAdmin.colStatus') }}</th>
                <th class="w-20">{{ t('systemAdmin.colActions') }}</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in resultPage.records" :key="row.id">
                <td
                  v-for="(column, index) in columns"
                  :key="column.field"
                  :data-label="index ? column.label : undefined"
                >
                  <span
                    class="block truncate"
                    :class="{ 'font-medium': index === 0 }"
                    :title="row[column.field]"
                  >
                    {{ row[column.field] || '—' }}
                  </span>
                </td>
                <td
                  :data-label="login ? t('audit.loginTime') : t('audit.time')"
                  class="tabular-nums"
                >
                  <span class="block truncate">
                    {{ displayTime(login ? row.createTime : row.startTime) }}
                  </span>
                </td>
                <td class="max-w-24">
                  <span
                    v-if="login"
                    class="badge block w-fit max-w-full truncate"
                    :title="row.platform"
                  >
                    {{ row.platform || '—' }}
                  </span>
                  <span
                    v-else
                    class="badge"
                    :class="{ active: row.status, danger: row.status === false }"
                  >
                    {{ statusText(row) }}
                  </span>
                </td>
                <td>
                  <div class="actions">
                    <button class="link" @click="selected = row">{{ t('common.details') }}</button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <Pagination
          :size="resultPage.size"
          :current="resultPage.current"
          :total="resultPage.total"
          @update:size="size = $event"
          @page="refresh"
        />
      </template>
    </div>
    <small class="muted">{{ t('audit.timeHint') }}</small>
  </section>
  <Editor
    v-if="selected"
    readonly
    :title="t('common.detailTitle', { page: title })"
    @close="selected = undefined"
  >
    <dl class="details">
      <div v-for="(value, label) in details" :key="label">
        <dt class="muted shrink-0">{{ label }}</dt>
        <dd class="break-all">{{ value ?? '—' }}</dd>
      </div>
    </dl>
  </Editor>
</template>
