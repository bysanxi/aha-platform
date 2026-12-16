<script setup lang="ts">
import SelectMenu from './SelectMenu.vue';
import UiCheckbox from './UiCheckbox.vue';
import { statusOptions } from './selectOptions';
import { t } from '../i18n';
import type { Organization, Resource, TreeKind } from '../api/iam';

import { computed, reactive } from 'vue';

import { iam, kinds, treeRows } from '../api/iam';
import Editor from './Editor.vue';

type Node = Organization | Resource;
const props = defineProps<{
  kind: TreeKind;
  mode: 'add' | 'edit' | 'remove';
  row?: Node;
  rows: { depth: number; node: Node }[];
}>();
defineEmits<{ close: []; saved: [message: string, buttonParent?: Node['id']] }>();
const existing = props.mode === 'add' ? undefined : props.row;
const org = props.kind === 'org';
const resource = existing && 'type' in existing ? existing : undefined;
const parent =
  props.mode === 'add'
    ? props.row
    : props.rows.find((r) => String(r.node.id) === String(existing?.parentId))?.node;
const name = (node: Node) => ('label' in node ? node.label : node.title);
const title = t(org ? 'tree.orgTitle' : 'tree.resourceTitle', {
  action: { add: t('common.add'), edit: t('settings.edit'), remove: t('settings.delete') }[
    props.mode
  ],
});
const excluded = new Set(existing ? treeRows<Node>([existing]).map((r) => r.node.id) : []);
const choices = props.rows.filter(
  (r) => !excluded.has(r.node.id) && 'type' in r.node && r.node.type !== 'button',
);
const common = reactive({
  parentId: parent?.id ?? 0,
  status: existing?.status ?? true,
  sequence: existing?.sequence ?? 0,
  description: existing?.description ?? '',
});
const fields = reactive({
  title: resource?.title ?? '',
  type: resource?.type ?? (parent ? 'menu' : 'directory'),
  clientId: resource?.clientId ?? (parent && 'type' in parent ? parent.clientId : 'pc-web'),
  path: resource?.path ?? '',
  component: resource?.url ?? resource?.component ?? '',
  permission: resource?.permission ?? '',
  icon: resource?.icon ?? '',
  visible: resource?.visible ?? true,
  keepAlive: resource?.keepAlive ?? false,
  shared: resource?.shared ?? false,
});
const button = computed(() => fields.type === 'button');
const external = computed(() => ['iframe', 'link'].includes(fields.type));
const organization = reactive({
  label: existing ? name(existing) : '',
  tel: existing && 'label' in existing ? (existing.tel ?? '') : '',
});
async function submit() {
  if (props.mode === 'remove' && existing) return iam.remove(props.kind, existing.id);
  const component = button.value ? '' : fields.component;
  const values = org
    ? organization
    : {
        ...fields,
        component: fields.type === 'directory' ? 'BasicLayout' : component,
        path: button.value ? '' : fields.path,
      };
  return iam.save(props.kind, existing?.id, { ...common, ...values });
}
</script>
<template>
  <Editor
    :title="title"
    :submit="submit"
    :danger="mode === 'remove'"
    :confirm-text="mode === 'remove' ? t('common.confirmDelete') : t('settings.save')"
    @close="$emit('close')"
    @saved="$emit('saved', $event, button && mode !== 'remove' ? common.parentId : undefined)"
  >
    <p v-if="mode === 'remove' && existing" class="break-all">
      {{ t('tree.delete', { name: name(existing) }) }}
      {{ org ? t('tree.removeUsers') : t('tree.removeGrants') }}
    </p>
    <template v-else>
      <template v-if="org">
        <p v-if="parent" class="muted break-all">{{ t('tree.parentOrg') }} · {{ name(parent) }}</p>
        <label>
          {{ t('tree.orgName') }}
          <input v-model.trim="organization.label" required maxlength="255" />
        </label>
        <label>
          {{ t('tree.phone') }}
          <input v-model.trim="organization.tel" maxlength="255" />
        </label>
      </template>
      <template v-else>
        <div class="grid grid-cols-2 gap-3">
          <label>
            {{ t('tree.resourceType') }}
            <SelectMenu
              v-model="fields.type"
              :disabled="!!existing || !parent"
              :options="Object.entries(kinds).map(([value, label]) => ({ value, label }))"
            />
          </label>
          <label>
            {{ t('tree.parentResource') }}
            <SelectMenu
              v-model="common.parentId"
              :options="[
                ...(fields.type === 'directory' ? [{ value: 0, label: t('tree.root') }] : []),
                ...choices.map(({ node, depth }) => ({
                  value: node.id,
                  label: '\u3000'.repeat(depth) + name(node),
                })),
              ]"
            />
          </label>
        </div>
        <div class="grid gap-3 sm:grid-cols-2">
          <label>
            {{ t('tree.resourceName') }}
            <input v-model.trim="fields.title" required maxlength="30" />
          </label>
          <label>
            {{ t('tree.permission') }}
            <input
              v-model.trim="fields.permission"
              :required="button"
              maxlength="100"
              :placeholder="t('tree.example')"
            />
          </label>
        </div>
        <template v-if="!button">
          <label>
            {{ t('tree.path') }}
            <input
              v-model.trim="fields.path"
              required
              pattern="/.*"
              maxlength="255"
              placeholder="/sys/user"
            />
          </label>
          <label v-if="fields.type !== 'directory'">
            {{ external ? t('tree.url') : t('tree.component') }}
            <input
              v-model.trim="fields.component"
              :type="external ? 'url' : 'text'"
              :required="external"
              maxlength="255"
              :placeholder="external ? 'https://' : '/et/system/user/index'"
            />
          </label>
          <div class="grid grid-cols-2 gap-3">
            <label>
              {{ t('tree.application') }}
              <input v-model.trim="fields.clientId" maxlength="255" />
            </label>
            <label>
              {{ t('tree.icon') }}
              <input v-model.trim="fields.icon" maxlength="255" />
            </label>
          </div>
          <div class="flex flex-wrap gap-3">
            <label class="choice">
              <UiCheckbox v-model="fields.visible" />
              {{ t('tree.visible') }}
            </label>
            <label class="choice">
              <UiCheckbox v-model="fields.keepAlive" />
              {{ t('tree.cache') }}
            </label>
          </div>
        </template>
      </template>
      <div class="grid grid-cols-2 gap-3">
        <label>
          {{ t('tree.sort') }}
          <input v-model.number="common.sequence" type="number" required min="0" max="2147483647" />
        </label>
        <label>
          {{ t('systemAdmin.colStatus') }}
          <SelectMenu v-model="common.status" :options="statusOptions()" />
        </label>
      </div>
      <label>
        {{ t('common.description') }}
        <textarea v-model.trim="common.description" :maxlength="org ? 255 : 200"></textarea>
      </label>
      <p v-if="!org && existing" class="muted">
        {{ t('tree.warning') }}
      </p>
    </template>
  </Editor>
</template>
