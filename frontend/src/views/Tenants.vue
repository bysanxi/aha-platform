<script setup lang="ts">
import SelectMenu from './SelectMenu.vue';
import { numericOptions, statusOptions } from './selectOptions';
import { t } from '../i18n';
import type { Initialization, Tenant } from '../api/iam';

import { computed, ref } from 'vue';

import { errorText } from '../api/http';
import { iam } from '../api/iam';
import { can, session } from '../auth/session';
import Editor from './Editor.vue';
import PageList from './PageList.vue';

const types = computed<Record<number, string>>(() => ({
  0: t('tenants.other'),
  1: t('tenants.enterprise'),
}));
const titles = computed(() => ({
  add: t('tenants.add'),
  edit: t('tenants.edit'),
  remove: t('tenants.remove'),
  init: t('tenants.init'),
}));
const action = ref<keyof typeof titles.value>();
const selected = ref<Tenant>();
const status = ref<Initialization>();
const problem = ref('');
const checking = ref(false);
async function check(row: Tenant) {
  checking.value = true;
  problem.value = '';
  status.value = undefined;
  try {
    const value = await iam.status(row.id);
    if (
      !value ||
      ![value.users, value.roots, value.roles, value.admins, value.grants].every((v) =>
        Number.isFinite(Number(v)),
      )
    )
      throw new Error(t('errors.tenant'));
    if (selected.value === row) status.value = value;
  } catch (error) {
    if (selected.value === row) problem.value = errorText(error);
  } finally {
    if (selected.value === row) checking.value = false;
  }
}
function fields(row?: Tenant) {
  return {
    name: row?.name || '',
    code: row?.code || '',
    type: row?.type ?? 0,
    status: row?.status ?? false,
    contactPerson: row?.contactPerson || '',
    contactPhone: row?.contactPhone || '',
    alias: row?.alias || '',
    email: row?.email || '',
    logo: row?.logo || '',
    description: row?.description || '',
  };
}
const form = ref(fields());
function open(mode: keyof typeof titles.value, row?: Tenant) {
  selected.value = row;
  form.value = fields(row);
  action.value = mode;
  if (mode === 'init' && selected.value) void check(selected.value);
}
async function submit() {
  if (action.value === 'init' && selected.value) return iam.init(selected.value.id);
  if (action.value === 'remove' && selected.value) return iam.remove('tenants', selected.value.id);
  const values = Object.fromEntries(Object.entries(form.value).filter(([, v]) => v !== ''));
  return iam.save('tenants', selected.value?.id, values);
}
</script>
<template>
  <PageList
    :title="t('nav.tenants')"
    :load="iam.tenants"
    :add="can('tenant:add')"
    :choices="types"
    filter="type"
    :column="t('common.type')"
    @create="open('add')"
  >
    <template #info="{ row }">{{ types[row.type] ?? row.type }}</template>
    <template #actions="{ row }">
      <button v-if="can('tenant:edit')" class="link" @click="open('edit', row)">
        {{ t('settings.edit') }}
      </button>
      <template v-if="session?.user.tenantCode !== row.code">
        <button
          v-if="can('tenant:init-script') && row.status"
          class="link"
          @click="open('init', row)"
        >
          {{ t('tenants.initialize') }}
        </button>
        <button v-if="can('tenant:remove')" class="link danger" @click="open('remove', row)">
          {{ t('settings.delete') }}
        </button>
      </template>
    </template>
    <template #dialog="{ saved }">
      <Editor
        v-if="action"
        :title="titles[action]"
        :danger="action === 'remove'"
        :blocked="
          action === 'init' &&
          (!status || !!Number(status.users) || !!Number(status.roots) || !!Number(status.roles))
        "
        :confirm-text="
          action === 'init'
            ? t('tenants.confirm')
            : action === 'remove'
              ? t('common.confirmDelete')
              : t('settings.save')
        "
        :submit="submit"
        :uncertain="action === 'init' ? t('tenants.uncertain') : undefined"
        @close="action = undefined"
        @saved="
          action = undefined;
          saved($event);
        "
      >
        <template v-if="action === 'init' || action === 'remove'">
          <p class="break-all">{{ form.name }} · {{ form.code }}</p>
          <template v-if="action === 'init'">
            <p v-if="checking" role="status">{{ t('tenants.checking') }}</p>
            <p v-else-if="problem" role="alert">
              {{ t('tenants.error', { message: problem }) }}
              <button v-if="selected" type="button" @click="check(selected)">
                {{ t('tasks.retry') }}
              </button>
            </p>
            <template v-else-if="status">
              <dl class="surface divide-y divide-[var(--soft)]">
                <div
                  v-for="(count, label) in {
                    [t('tenants.roots')]: status.roots,
                    [t('users.user')]: status.users,
                    [t('tenants.admins')]: status.admins,
                    [t('tenants.roles')]: status.roles,
                    [t('roles.grants')]: status.grants,
                  }"
                  :key="label"
                  class="flex justify-between px-3 py-2"
                >
                  <dt class="muted text-sm">{{ label }}</dt>
                  <dd class="tabular-nums">{{ count }}</dd>
                </div>
              </dl>
              <p
                v-if="Number(status.users) || Number(status.roots) || Number(status.roles)"
                class="muted"
              >
                {{ t('tenants.exists') }}
              </p>
              <p v-else>
                {{ t('tenants.warning', { phone: form.contactPhone }) }}
              </p>
            </template>
          </template>
          <p v-else>{{ t('tenants.deleteHint') }}</p>
        </template>
        <template v-else>
          <div class="grid gap-3 sm:grid-cols-2">
            <label>
              {{ t('tenants.name') }}
              <input v-model.trim="form.name" required minlength="2" maxlength="30" />
            </label>
            <label>
              {{ t('login.tenant') }}
              <input
                v-model.trim="form.code"
                required
                minlength="2"
                maxlength="6"
                :readonly="action === 'edit'"
              />
            </label>
            <label>
              {{ t('common.type') }}
              <SelectMenu v-model="form.type" :options="numericOptions(types)" />
            </label>
            <label>
              {{ t('systemAdmin.colStatus') }}
              <SelectMenu
                v-model="form.status"
                :disabled="form.code === session?.user.tenantCode && action === 'edit'"
                :options="statusOptions()"
              />
            </label>
            <label>
              {{ t('tenants.contact') }}
              <input v-model.trim="form.contactPerson" required minlength="2" maxlength="30" />
            </label>
            <label>
              {{ t('tenants.phone') }}
              <input v-model.trim="form.contactPhone" required minlength="2" maxlength="30" />
            </label>
            <label>
              {{ t('tenants.alias') }}
              <input v-model.trim="form.alias" minlength="2" maxlength="8" />
            </label>
            <label>
              {{ t('systemAdmin.colEmail') }}
              <input v-model.trim="form.email" type="email" maxlength="30" />
            </label>
          </div>
          <label>
            {{ t('tenants.logo') }}
            <input v-model.trim="form.logo" minlength="2" maxlength="256" />
          </label>
          <label>
            {{ t('common.description') }}
            <textarea v-model.trim="form.description" minlength="2" maxlength="256"></textarea>
          </label>
          <p v-if="selected?.status && !form.status" class="danger">
            {{ t('tenants.disabled') }}
          </p>
        </template>
      </Editor>
    </template>
  </PageList>
</template>
