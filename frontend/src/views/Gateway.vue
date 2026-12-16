<script setup lang="ts">
import SelectMenu from './SelectMenu.vue';
import { textOptions } from './selectOptions';
import { t } from '../i18n';
import type { Action, Kind, Rule } from '../api/gateway';

import Pagination from './Pagination.vue';
import { computed, onMounted, onUnmounted, ref, shallowRef, watch } from 'vue';

import { Plus, RefreshCw } from 'lucide-vue-next';

import { editable, gatewayTitles, listRules, paths } from '../api/gateway';
import { ApiError, errorText } from '../api/http';
import { can } from '../auth/session';
import GatewayEditor from './GatewayEditor.vue';
import ListSearch from './ListSearch.vue';

const props = defineProps<{ kind: Kind }>();
const route = props.kind === 'route';
const limit = props.kind === 'limit';
const title = computed(() => gatewayTitles[props.kind]);
const labels = computed(() =>
  route
    ? [t('common.all'), t('gateway.published'), t('gateway.unpublished')]
    : [t('common.all'), t('common.enabled'), t('common.disabled')],
);
const searchLabel = computed(() =>
  route ? t('gateway.searchRoute') : limit ? t('gateway.searchLimit') : t('gateway.searchIp'),
);
const targetLabel = computed(() =>
  route ? t('gateway.target') : limit ? t('gateway.threshold') : t('gateway.ip'),
);
const keyword = ref('');
const method = ref('');
const status = ref(0);
const current = ref(1);
const size = ref(10);
const rows = shallowRef<Rule[]>();
const loading = ref(true);
const error = ref('');
const note = ref('');
const write = computed(
  () => rows.value !== undefined && !error.value && can(`dev:gateway:${props.kind}:write`),
);
const dialog = ref<{ action: Action; row?: Rule }>();
const filtered = computed(() =>
  (rows.value ?? []).filter((row) => {
    const text = [row.id, row.name, row.uri, row.ip, paths(row), row.description]
      .join(' ')
      .toLowerCase();
    return (
      (!method.value || row.method === method.value) &&
      (!status.value || row.status === (status.value === 1)) &&
      text.includes(keyword.value.trim().toLowerCase())
    );
  }),
);
const pages = computed(() => Math.max(1, Math.ceil(filtered.value.length / size.value)));
const page = computed(() =>
  filtered.value.slice((current.value - 1) * size.value, current.value * size.value),
);
watch([keyword, status, size, method], () => {
  current.value = 1;
});
let controller: AbortController | undefined;
async function refresh() {
  controller?.abort();
  controller = new AbortController();
  const { signal } = controller;
  loading.value = true;
  error.value = '';
  try {
    const result = await listRules(props.kind, signal);
    if (signal.aborted) return;
    rows.value = result;
    current.value = Math.min(current.value, pages.value);
  } catch (error_) {
    if (!signal.aborted)
      error.value =
        error_ instanceof ApiError && error_.code === 404
          ? t('gateway.notAvailable')
          : errorText(error_);
  } finally {
    if (!signal.aborted) loading.value = false;
  }
}
function saved() {
  const action = dialog.value?.action;
  dialog.value = undefined;
  const savedMessage = route ? t('gateway.savedRoute') : t('gateway.savedRule');
  note.value = action
    ? {
        publish: t('gateway.publishedHint'),
        offline: t('gateway.offlineHint'),
        delete: t('gateway.deleted'),
        edit: savedMessage,
        add: savedMessage,
        detail: '',
      }[action]
    : '';
  void refresh();
}
onMounted(refresh);
onUnmounted(() => controller?.abort());
</script>
<template>
  <h1>{{ title }}</h1>
  <section class="grid min-w-0 grid-cols-1 gap-3">
    <div class="list-toolbar">
      <div class="segments">
        <button v-for="(s, i) in labels" :key="s" :aria-pressed="status === i" @click="status = i">
          {{ s }}
        </button>
      </div>
      <SelectMenu
        v-if="!route"
        v-model="method"
        :aria-label="t('gateway.method')"
        :options="[
          { value: '', label: t('gateway.allMethods') },
          ...textOptions(['ALL', 'GET', 'POST', 'PUT', 'DELETE', 'PATCH', 'OPTIONS', 'HEAD']),
        ]"
      />
      <div class="filters">
        <ListSearch v-model="keyword" :label="searchLabel" />
        <div class="toolbar-actions">
          <button
            type="button"
            class="icon"
            :aria-label="t('common.refresh', { page: title })"
            :disabled="loading"
            @click="refresh"
          >
            <RefreshCw :class="{ 'animate-spin': loading }" />
          </button>
          <button
            type="button"
            v-if="write"
            class="primary"
            :disabled="loading"
            @click="dialog = { action: 'add' }"
          >
            <Plus />
            {{ route ? t('gateway.addRoute') : t('gateway.addRule') }}
          </button>
        </div>
      </div>
    </div>
    <p v-if="note" class="muted" role="status">{{ note }}</p>
    <div class="surface user-list" :aria-busy="loading">
      <div v-if="error" role="alert" class="p-6 text-center">
        {{ error }}
        <button @click="refresh">{{ t('tasks.retry') }}</button>
      </div>
      <p v-else-if="!rows || page.length === 0" class="muted py-14 text-center" role="status">
        {{
          !rows
            ? t('systemAdmin.loading')
            : keyword || method || status
              ? t('common.noResults')
              : t('common.empty', { page: title })
        }}
      </p>
      <template v-else>
        <div :class="{ 'overflow-x-auto': route }">
          <table :aria-label="title" :class="{ 'route-list': route }">
            <thead>
              <tr>
                <th>{{ route ? t('gateway.service') : t('gateway.pathMethod') }}</th>
                <th v-if="route">{{ t('gateway.routeId') }}</th>
                <th class="w-auto">{{ targetLabel }}</th>
                <th :class="{ 'route-type': route }">
                  {{ route ? t('common.type') : t('gateway.hits') }}
                </th>
                <th :class="{ 'route-status': route }">{{ t('systemAdmin.colStatus') }}</th>
                <th :class="!write ? 'w-20' : route ? 'w-40 route-actions' : 'w-32 few-actions'">
                  {{ t('systemAdmin.colActions') }}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in page" :key="row.id">
                <template v-if="route">
                  <td>
                    <button
                      v-if="row.name"
                      class="link name"
                      :title="row.name"
                      @click="dialog = { action: 'detail', row }"
                    >
                      <span class="block truncate">{{ row.name }}</span>
                    </button>
                    <span v-else class="muted">—</span>
                  </td>
                  <td :data-label="t('gateway.routeId')">
                    <span class="muted block truncate" :title="row.id">{{ row.id }}</span>
                  </td>
                  <td :data-label="targetLabel">
                    <span class="block truncate" :title="row.uri">{{ row.uri || '—' }}</span>
                  </td>
                </template>
                <template v-else>
                  <td>
                    <button class="link name break-all" @click="dialog = { action: 'detail', row }">
                      {{ row.path }}
                    </button>
                    <small class="muted block">{{ row.method }}</small>
                  </td>
                  <td :data-label="targetLabel" class="tabular-nums">
                    {{
                      limit
                        ? t(row.range === 1 ? 'gateway.perIpCount' : 'gateway.globalCount', {
                            n: row.total,
                          })
                        : row.ip
                    }}
                  </td>
                </template>
                <td :data-label="route ? t('common.type') : t('gateway.hits')" class="tabular-nums">
                  {{
                    route
                      ? row.dynamic
                        ? t('gateway.dynamic')
                        : t('gateway.initial')
                      : (row.visits ?? '—')
                  }}
                  <small v-if="route && row.registered === false" class="danger block">
                    {{ t('gateway.missing') }}
                  </small>
                </td>
                <td>
                  <span class="badge" :class="{ active: row.status }">
                    {{ labels[row.status ? 1 : 2] }}
                  </span>
                </td>
                <td>
                  <div class="actions">
                    <button class="link" @click="dialog = { action: 'detail', row }">
                      {{ t('common.details') }}
                    </button>
                    <template v-if="write && (!route || row.dynamic)">
                      <button
                        v-if="editable(kind, row)"
                        class="link"
                        :disabled="loading"
                        @click="dialog = { action: 'edit', row }"
                      >
                        {{ t('settings.edit') }}
                      </button>
                      <button
                        v-if="route"
                        class="link"
                        :disabled="loading"
                        @click="
                          dialog = {
                            action: row.status ? 'offline' : 'publish',
                            row,
                          }
                        "
                      >
                        {{ row.status ? t('gateway.offline') : t('gateway.publish') }}
                      </button>
                      <button
                        v-if="!route || !row.status"
                        class="link danger"
                        :disabled="loading"
                        @click="dialog = { action: 'delete', row }"
                      >
                        {{ t('settings.delete') }}
                      </button>
                    </template>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <Pagination
          v-model:size="size"
          :current="current"
          :total="filtered.length"
          @page="current = $event"
        />
      </template>
    </div>
    <small v-if="!error" class="muted leading-relaxed">
      {{ route ? t('gateway.routeHint') : limit ? t('gateway.limitHint') : t('gateway.ipHint') }}
    </small>
  </section>
  <GatewayEditor
    v-if="dialog"
    v-bind="dialog"
    :kind="kind"
    @close="dialog = undefined"
    @saved="saved"
  />
</template>
