<script setup lang="ts">
import { t } from '../i18n';
import type { Organization, Resource, TreeKind } from '../api/iam';
import type { Id } from '../api/users';

import { computed, onMounted, onUnmounted, ref, shallowRef, watch } from 'vue';

import {
  ChevronsDownUp,
  ChevronsUpDown,
  ChevronDown,
  ChevronRight,
  CornerDownRight,
  Plus,
  RefreshCw,
} from 'lucide-vue-next';

import { errorText } from '../api/http';
import { iam, kinds, treeRows } from '../api/iam';
import { can, initialize } from '../auth/session';
import ListSearch from './ListSearch.vue';
import CopyValue from './CopyValue.vue';
import MatchedText from './MatchedText.vue';
import TreeMore from './TreeMore.vue';
import TreeEditor from './TreeEditor.vue';

type Node = Organization | Resource;
const props = defineProps<{ kind: TreeKind }>();
const org = props.kind === 'org';
const title = computed(() => (org ? t('nav.organizations') : t('nav.resources')));
const prefix = org ? 'sys:org:' : 'sys:menu:';
const nodes = shallowRef<Node[]>();
const rows = computed(() => treeRows<Node>(nodes.value ?? []));
const keyword = ref('');
const query = computed(() => keyword.value.trim().toLowerCase());
const closed = ref(new Set<Id>());
const openButtons = ref(new Set<Id>());
const searchOverrides = ref(new Set<Id>());
watch(query, () => searchOverrides.value.clear());
function isButton(node: Node) {
  return 'type' in node && node.type === 'button';
}
function hasBranches(node: Node) {
  return node.children?.some((child) => !isButton(child));
}
const branchIds = computed(() =>
  rows.value.filter(({ node }) => hasBranches(node)).map(({ node }) => node.id),
);
const allExpanded = computed(
  () => branchIds.value.length > 0 && !branchIds.value.some((id) => closed.value.has(id)),
);
const loading = ref(false);
const error = ref('');
const message = ref('');
const dialog = ref<{ mode: 'add' | 'edit' | 'remove'; row?: Node }>();
const label = (node: Node) => ('label' in node ? node.label : node.title);
const allowAdd = computed(() => can(prefix + 'add'));
const allowEdit = computed(() => can(prefix + 'edit'));
function removable(node: Node) {
  return (
    can(prefix + 'remove') && (!org || String(node.parentId) !== '0') && !node.children?.length
  );
}
const showActions = computed(
  () => allowAdd.value || allowEdit.value || visible.value.some(({ node }) => removable(node)),
);
function matches(node: Node) {
  const fields = 'type' in node ? [node.title, node.permission, node.path] : [node.label, node.tel];
  return fields.some((field) => field?.toLowerCase().includes(query.value));
}
type TreeRow = {
  node: Node;
  depth: number;
  buttonCount: number;
  buttonsVisible: boolean;
};
// Keep the full tree for editing. Only the displayed rows are filtered and grouped.
function displayRows(items: Node[], depth = 0): TreeRow[] {
  const result: TreeRow[] = [];
  for (const node of items) {
    const children: Node[] = node.children ?? [];
    const buttons = children.filter(isButton);
    const matched = query.value ? buttons.filter(matches) : [];
    const nested =
      query.value || !closed.value.has(node.id)
        ? displayRows(
            children.filter((child) => !isButton(child)),
            depth + 1,
          )
        : [];
    if (query.value && !matches(node) && !matched.length && !nested.length) continue;
    const available = matched.length ? matched : buttons;
    // A permission match opens its group until the user toggles it or changes the search.
    const buttonsVisible = query.value
      ? Boolean(matched.length) !== searchOverrides.value.has(node.id)
      : openButtons.value.has(node.id);
    result.push({ node, depth, buttonCount: available.length, buttonsVisible });
    for (const child of buttonsVisible ? available : []) {
      result.push({ node: child, depth: depth + 1, buttonCount: 0, buttonsVisible: false });
    }
    result.push(...nested);
  }
  return result;
}
const visible = computed(() => displayRows(nodes.value ?? []));
function toggle(set: Set<Id>, id: Id) {
  if (set.has(id)) set.delete(id);
  else set.add(id);
}
function toggleAll() {
  if (allExpanded.value) {
    closed.value = new Set(branchIds.value);
    openButtons.value.clear();
  } else closed.value.clear();
}
let controller: AbortController | undefined;
async function refresh() {
  controller?.abort();
  controller = new AbortController();
  const { signal } = controller;
  error.value = '';
  loading.value = true;
  try {
    const result = await (org ? iam.orgs(signal) : iam.resources(signal));
    if (!Array.isArray(result)) throw new Error(t('errors.tree'));
    if (!signal.aborted) nodes.value = result;
  } catch (error_) {
    if (!signal.aborted) error.value = errorText(error_);
  } finally {
    if (!signal.aborted) loading.value = false;
  }
}
async function saved(text: string, buttonParent?: Id) {
  if (buttonParent !== undefined) openButtons.value.add(buttonParent);
  else if (dialog.value?.mode === 'add' && dialog.value.row)
    closed.value.delete(dialog.value.row.id);
  dialog.value = undefined;
  message.value = text;
  await refresh();
  if (!org) {
    try {
      await initialize();
    } catch {
      message.value = t('tree.refreshFailed', { message: text });
    }
  }
}
onMounted(refresh);
onUnmounted(() => controller?.abort());
</script>
<template>
  <h1>{{ title }}</h1>
  <section class="grid min-w-0 grid-cols-1 gap-3">
    <div class="list-toolbar">
      <button
        type="button"
        class="plain"
        :disabled="loading || !!error || !!query || !branchIds.length"
        @click="toggleAll"
      >
        <ChevronsDownUp v-if="allExpanded" />
        <ChevronsUpDown v-else />
        {{ t(allExpanded ? 'tree.collapseAll' : 'tree.expandAll') }}
      </button>
      <div class="filters">
        <ListSearch v-model="keyword" :label="org ? t('tree.searchOrg') : t('tree.searchMenu')" />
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
            v-if="!org && allowAdd"
            class="primary"
            @click="dialog = { mode: 'add' }"
          >
            <Plus />
            {{ t('tree.addDirectory') }}
          </button>
        </div>
      </div>
    </div>
    <p v-if="message" role="status" class="muted">{{ message }}</p>
    <div class="surface" :aria-busy="loading">
      <p v-if="error" class="p-6 text-center" role="alert">
        {{ error }}
        <button @click="refresh">{{ t('tasks.retry') }}</button>
      </p>
      <p v-else-if="!nodes || visible.length === 0" role="status" class="muted py-14 text-center">
        {{
          !nodes
            ? t('systemAdmin.loading')
            : query
              ? t('common.noResults')
              : org
                ? t('tree.emptyOrg')
                : t('tree.emptyResources')
        }}
      </p>
      <div v-else class="overflow-x-auto">
        <table
          class="tree-table"
          :class="{ 'org-table': org, 'has-actions': showActions }"
          :aria-label="title"
        >
          <thead>
            <tr>
              <th>{{ t(org ? 'tree.orgName' : 'tree.menuName') }}</th>
              <template v-if="org">
                <th>{{ t('tree.phone') }}</th>
                <th class="tree-sort">{{ t('tree.sort') }}</th>
              </template>
              <template v-else>
                <th class="tree-kind">{{ t('common.type') }}</th>
                <th>{{ t('tree.route') }}</th>
                <th>{{ t('tree.permission') }}</th>
                <th class="tree-buttons">{{ t('tree.buttons') }}</th>
              </template>
              <th class="tree-status">{{ t('systemAdmin.colStatus') }}</th>
              <th v-if="showActions" class="tree-actions">{{ t('systemAdmin.colActions') }}</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="{ node, depth, buttonCount, buttonsVisible } in visible"
              :key="node.id"
              :class="{ 'permission-row': isButton(node) }"
            >
              <td>
                <div
                  class="flex min-w-0 items-center gap-1"
                  :style="{ paddingLeft: Math.min(depth, 5) * 16 + 'px' }"
                >
                  <button
                    v-if="hasBranches(node)"
                    class="icon shrink-0"
                    :disabled="!!query"
                    :aria-label="
                      t(!query && closed.has(node.id) ? 'tree.expand' : 'tree.collapse', {
                        name: label(node),
                      })
                    "
                    :aria-expanded="!!query || !closed.has(node.id)"
                    @click="toggle(closed, node.id)"
                  >
                    <ChevronRight v-if="!query && closed.has(node.id)" />
                    <ChevronDown v-else />
                  </button>
                  <span v-else class="muted grid w-7 shrink-0 place-items-center">
                    <CornerDownRight v-if="isButton(node)" />
                  </span>
                  <MatchedText
                    class="font-medium"
                    :text="label(node)"
                    :title="label(node)"
                    :query="query"
                  />
                </div>
              </td>
              <template v-if="'label' in node">
                <td class="truncate tabular-nums" :title="node.tel">
                  <MatchedText :text="node.tel || '—'" :query="query" />
                </td>
                <td class="tabular-nums">{{ node.sequence ?? '—' }}</td>
              </template>
              <template v-else>
                <td class="muted truncate text-sm" :title="kinds[node.type]">
                  {{ kinds[node.type] }}
                </td>
                <td><CopyValue :value="node.path" :query="query" /></td>
                <td :colspan="isButton(node) ? 2 : 1">
                  <CopyValue :value="node.permission" :query="query" />
                </td>
                <td v-if="!isButton(node)" class="tree-buttons">
                  <button
                    v-if="buttonCount"
                    class="gap-1 px-2 text-sm tabular-nums"
                    :aria-label="
                      t('tree.permissionsFor', { name: label(node), count: buttonCount })
                    "
                    :aria-expanded="buttonsVisible"
                    @click="toggle(query ? searchOverrides : openButtons, node.id)"
                  >
                    {{ buttonCount }}
                    <ChevronDown v-if="buttonsVisible" class="muted size-3" />
                    <ChevronRight v-else class="muted size-3" />
                  </button>
                  <span v-else class="muted">—</span>
                </td>
              </template>
              <td class="tree-status">
                <span class="badge" :class="{ active: node.status }">
                  {{ node.status ? t('common.enabled') : t('common.disabled') }}
                </span>
              </td>
              <td v-if="showActions">
                <div class="actions">
                  <button
                    v-if="allowAdd && !isButton(node)"
                    class="link"
                    @click="dialog = { mode: 'add', row: node }"
                  >
                    {{ t('tree.addChild') }}
                  </button>
                  <button
                    v-if="allowEdit"
                    class="link"
                    @click="dialog = { mode: 'edit', row: node }"
                  >
                    {{ t('settings.edit') }}
                  </button>
                  <TreeMore
                    v-if="removable(node)"
                    :name="label(node)"
                    @remove="dialog = { mode: 'remove', row: node }"
                  />
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </section>
  <TreeEditor
    v-if="dialog"
    v-bind="dialog"
    :kind="kind"
    :rows="rows"
    @close="dialog = undefined"
    @saved="saved"
  />
</template>
