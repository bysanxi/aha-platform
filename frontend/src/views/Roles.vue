<script setup lang="ts">
import { t } from '../i18n';
import type { Role } from '../api/iam';

import { ref } from 'vue';

import { iam, scopes } from '../api/iam';
import { can, initialize } from '../auth/session';
import PageList from './PageList.vue';
import RoleDialog from './RoleDialog.vue';

const action = ref<'add' | 'edit' | 'grants' | 'members' | 'remove'>();
const selected = ref<Role>();
function open(mode: typeof action.value, role?: Role) {
  selected.value = role;
  action.value = mode;
}
async function refreshAccess(text: string, saved: (message: string) => void) {
  action.value = undefined;
  try {
    await initialize();
    saved(text);
  } catch {
    saved(t('roles.refreshFailed', { message: text }));
  }
}
</script>
<template>
  <PageList
    :title="t('nav.roles')"
    :load="iam.roles"
    :add="can('sys:role:add')"
    :choices="scopes"
    filter="scopeType"
    :column="t('roles.scope')"
    @create="open('add')"
  >
    <template #info="{ row }">
      {{ scopes[row.scopeType] || t('theme.system') }}
    </template>
    <template #actions="{ row }">
      <button v-if="can('sys:role:assign-users')" class="link" @click="open('members', row)">
        {{ t('roles.members') }}
      </button>
      <button v-if="can('sys:role:assign-resource')" class="link" @click="open('grants', row)">
        {{ t('roles.assign') }}
      </button>
      <template v-if="!row.readonly && !row.superRole">
        <button v-if="can('sys:role:edit')" class="link" @click="open('edit', row)">
          {{ t('settings.edit') }}
        </button>
        <button v-if="can('sys:role:remove')" class="link danger" @click="open('remove', row)">
          {{ t('settings.delete') }}
        </button>
      </template>
    </template>
    <template #dialog="{ saved }">
      <RoleDialog
        v-if="action"
        :action="action"
        :role="selected"
        @close="action = undefined"
        @saved="refreshAccess($event, saved)"
      />
    </template>
  </PageList>
</template>
