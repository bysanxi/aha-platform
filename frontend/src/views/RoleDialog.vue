<script setup lang="ts">
import SelectMenu from './SelectMenu.vue';
import UiCheckbox from './UiCheckbox.vue';
import { numericOptions, statusOptions } from './selectOptions';
import { t } from '../i18n';
import type { Role } from '../api/iam';

import { computed, onMounted, ref } from 'vue';

import { ApiError, errorText } from '../api/http';
import { grantIds, iam, kinds, scopes, treeRows } from '../api/iam';
import Editor from './Editor.vue';
import ListSearch from './ListSearch.vue';

const props = defineProps<{
  action: 'add' | 'edit' | 'grants' | 'members' | 'remove';
  role?: Role;
}>();
defineEmits<{ close: []; saved: [message: string] }>();
const titles = {
  add: t('roles.add'),
  edit: t('roles.edit'),
  remove: t('roles.remove'),
  members: t('roles.assignMembers'),
  grants: t('roles.assign'),
};
const role = props.role;
const mode = props.action;
const assigning = mode === 'grants' || mode === 'members';
const form = ref({
  name: role?.name ?? '',
  code: role?.code ?? '',
  description: role?.description ?? '',
  scopeType: role?.scopeType ?? 10,
  status: role?.status ?? true,
});
const loading = ref(true);
const error = ref('');
const search = ref('');
const selected = ref<string[]>([]);
const choices = ref<{ depth: number; hint?: string; id: string; label: string }[]>([]);
const filtered = computed(() =>
  choices.value.filter((item) =>
    `${item.label} ${item.hint ?? ''}`.toLowerCase().includes(search.value.trim().toLowerCase()),
  ),
);
const available = computed(() => new Set(choices.value.map((item) => item.id)));
const unavailable = computed(() => selected.value.some((id) => !available.value.has(id)));
async function load() {
  loading.value = true;
  error.value = '';
  try {
    if (mode === 'members' && role) {
      const result = await iam.members(role.id);
      choices.value = result.userRoleDetails.map((u) => ({
        id: String(u.id),
        label: u.nickname,
        hint: u.username,
        depth: 0,
      }));
      selected.value = result.originTargetKeys.map(String);
    } else if (mode === 'grants' && role) {
      const [resources, grants] = await Promise.all([iam.resources(), iam.grants(role.id)]);
      choices.value = treeRows(resources).map(({ node, depth }) => ({
        id: String(node.id),
        label: node.title,
        depth,
        hint: [kinds[node.type], node.permission, node.status ? '' : t('common.disable')]
          .filter(Boolean)
          .join(' · '),
      }));
      selected.value = grantIds(grants);
    } else if (mode === 'add' || mode === 'edit') {
      const [orgs, detail] = await Promise.all([
        iam.orgs(),
        role ? iam.detail(role.id) : undefined,
      ]);
      choices.value = treeRows(orgs).map(({ node, depth }) => ({
        id: String(node.id),
        label: node.label,
        depth,
      }));
      selected.value = (detail?.orgIdList ?? []).map(String);
      if (detail)
        form.value = {
          name: detail.name,
          code: detail.code,
          description: detail.description ?? '',
          status: detail.status,
          scopeType: detail.scopeType,
        };
    }
  } catch (error_) {
    error.value = errorText(error_);
  } finally {
    loading.value = false;
  }
}
onMounted(load);
async function submit() {
  if (role) {
    if (mode === 'remove') return iam.remove('roles', role.id);
    if (mode === 'members') return iam.setMembers(role.id, selected.value);
    if (mode === 'grants') return iam.setGrants(role.id, selected.value);
  }
  if (form.value.scopeType === 20 && selected.value.length === 0)
    throw new ApiError(400, t('roles.selectOrg'));
  return iam.save('roles', role?.id, {
    ...form.value,
    orgIdList: form.value.scopeType === 20 ? selected.value : [],
  });
}
</script>
<template>
  <Editor
    :title="titles[action] + (role ? ` · ${role.name}` : '')"
    :danger="action === 'remove'"
    :confirm-text="
      action === 'remove'
        ? t('common.confirmDelete')
        : assigning
          ? t('roles.confirm')
          : t('settings.save')
    "
    :blocked="loading || !!error || unavailable"
    :submit="submit"
    @close="$emit('close')"
    @saved="$emit('saved', $event)"
  >
    <p v-if="loading" role="status">{{ t('systemAdmin.loading') }}</p>
    <p v-else-if="error" role="alert">
      {{ error }}
      <button type="button" @click="load">{{ t('tasks.retry') }}</button>
    </p>
    <p v-else-if="action === 'remove'">{{ t('roles.deleteHint') }}</p>
    <template v-else>
      <template v-if="!assigning">
        <label>
          {{ t('roles.name') }}
          <input v-model.trim="form.name" required maxlength="30" />
        </label>
        <label>
          {{ t('roles.code') }}
          <input v-model.trim="form.code" required maxlength="20" />
        </label>
        <div class="grid grid-cols-2 gap-3">
          <label>
            {{ t('systemAdmin.colStatus') }}
            <SelectMenu v-model="form.status" :options="statusOptions()" />
          </label>
          <label>
            {{ t('roles.scope') }}
            <SelectMenu v-model="form.scopeType" :options="numericOptions(scopes)" />
          </label>
        </div>
        <label>
          {{ t('common.description') }}
          <textarea v-model.trim="form.description" maxlength="100"></textarea>
        </label>
      </template>
      <template v-if="assigning || form.scopeType === 20">
        <p v-if="mode === 'grants'" class="muted">
          {{ t('roles.grantHint') }}
        </p>
        <div class="flex flex-wrap items-center justify-between gap-3">
          <ListSearch
            v-model="search"
            :label="
              mode === 'members'
                ? t('roles.searchMember')
                : mode === 'grants'
                  ? t('roles.searchGrant')
                  : t('roles.searchOrg')
            "
          />
          <span class="muted shrink-0 text-sm tabular-nums" aria-live="polite">
            {{ t('roles.selected', { n: selected.length }) }}
          </span>
        </div>
        <div class="max-h-[40vh] divide-y divide-[var(--soft)] overflow-auto rounded-lg border">
          <label
            v-for="item in filtered"
            :key="item.id"
            class="choice has-[:checked]:bg-[var(--soft)]"
            :style="{ paddingLeft: `${12 + Math.min(item.depth, 6) * 15}px` }"
          >
            <UiCheckbox v-model="selected" :value="item.id" />
            <span class="break-all">
              {{ item.label }}
              <small class="muted block">{{ item.hint }}</small>
            </span>
          </label>
          <p v-if="filtered.length === 0" class="muted p-4 text-center">
            {{ search ? t('common.noResults') : t('roles.empty') }}
          </p>
        </div>
        <p v-if="unavailable" role="alert" class="danger">
          {{ t('roles.unavailable') }}
        </p>
        <p v-else-if="assigning" class="muted">
          {{
            selected.length > 0
              ? t('roles.replace')
              : mode === 'members'
                ? t('roles.clearMembers')
                : t('roles.clearGrants')
          }}
        </p>
      </template>
    </template>
  </Editor>
</template>
