<script setup lang="ts">
import SelectMenu from './SelectMenu.vue';
import UiCheckbox from './UiCheckbox.vue';
import { statusOptions, textOptions } from './selectOptions';
import { t } from '../i18n';
import type { Action, Kind, Rule } from '../api/gateway';

import { reactive } from 'vue';

import { localTime, paths, saveRule } from '../api/gateway';
import { ApiError } from '../api/http';
import Editor from './Editor.vue';

const props = defineProps<{ action: Action; kind: Kind; row?: Rule }>();
defineEmits<{ close: []; saved: [] }>();
const { action, kind, row } = props;
const title = t('gateway.' + kind + 'Title', {
  action: {
    add: t('common.create'),
    edit: t('settings.edit'),
    detail: t('common.view'),
    delete: t('settings.delete'),
    publish: t('gateway.publish'),
    offline: t('gateway.offline'),
  }[action],
});
const route = kind === 'route';
const limit = kind === 'limit';
const form = reactive({
  id: row?.id ?? '',
  name: row?.name ?? '',
  order: row?.order ?? 0,
  paths: row ? paths(row) : '',
  strip: Number(row?.filters?.[0]?.args?.[0]?.value ?? 0),
  method: row?.method ?? 'GET',
  status: row?.status ?? false,
  range: row?.range ?? 1,
  total: row?.total ?? 60,
  ip: row?.ip ?? '',
  blacklist: row?.blacklist ?? false,
  start: localTime(row?.startTime),
  end: localTime(row?.endTime),
  description: row?.description ?? '',
});
const confirm = {
  delete: t('common.confirmDelete'),
  publish: t('gateway.confirmPublish'),
  offline: t('gateway.confirmOffline'),
  add: t('settings.save'),
  edit: t('settings.save'),
  detail: t('settings.privacyDialogClose'),
}[action];
async function submit() {
  const data: Partial<Rule> = { description: form.description };
  if (action === 'add' || action === 'edit') {
    if (route) {
      const args = form.paths.split(/[,，]/).map((p) => p.trim());
      Object.assign(data, {
        id: form.id,
        name: form.name,
        uri: `lb://${form.name}`,
        order: form.order,
        predicates: [{ name: 'Path', args }],
        filters: form.strip
          ? [
              {
                name: 'StripPrefix',
                args: [{ key: 'parts', value: String(form.strip) }],
              },
            ]
          : [],
      });
    } else {
      if (form.start && form.end && form.start >= form.end)
        throw new ApiError(400, t('gateway.invalidTime'));
      Object.assign(
        data,
        {
          id: row?.id,
          status: form.status,
          method: form.method,
          path: form.paths,
          startTime: form.start ? new Date(form.start).toISOString() : null,
          endTime: form.end ? new Date(form.end).toISOString() : null,
        },
        limit
          ? { range: form.range, total: form.total, blacklist: form.blacklist }
          : { ip: form.ip },
      );
    }
  }
  return saveRule(kind, action, row, data);
}
</script>
<template>
  <Editor
    :title="title"
    :submit="submit"
    :readonly="action === 'detail'"
    :confirm-text="confirm"
    :danger="action === 'delete' || action === 'offline'"
    @close="$emit('close')"
    @saved="$emit('saved')"
  >
    <template v-if="action === 'delete' || action === 'publish' || action === 'offline'">
      <p class="break-all">{{ route ? row?.id : row?.method }} · {{ form.paths }} {{ row?.ip }}</p>
      <p>
        {{
          action === 'delete'
            ? t('gateway.deleteHint')
            : action === 'publish'
              ? t('gateway.publishHint', { uri: row?.uri })
              : t('gateway.removeHint')
        }}
      </p>
    </template>
    <template v-else-if="action === 'detail' && row">
      <dl class="details break-all">
        <div v-if="route">
          <dt class="muted">{{ t('gateway.service') }}</dt>
          <dd>{{ row.name || '—' }}</dd>
        </div>
        <div>
          <dt class="muted">{{ t(route ? 'gateway.routeId' : 'gateway.ruleId') }}</dt>
          <dd>{{ row.id }}</dd>
        </div>
        <div>
          <dt class="muted">{{ t('gateway.match') }}</dt>
          <dd>{{ row.method }} {{ form.paths || '—' }}</dd>
        </div>
        <template v-if="route">
          <div>
            <dt class="muted">{{ t('gateway.destination') }}</dt>
            <dd>{{ row.uri }} · {{ row.order ?? '—' }}</dd>
          </div>
          <div>
            <dt class="muted">{{ t('gateway.filters') }}</dt>
            <dd v-for="f in row.filters" :key="f.name">
              {{ f.name }}
              {{ f.args?.map((a) => `${a.key}=${a.value}`).join('，') }}
            </dd>
            <dd v-if="!row.filters?.length">{{ t('common.none') }}</dd>
          </div>
        </template>
        <template v-else>
          <div>
            <dt class="muted">{{ limit ? t('gateway.policy') : t('gateway.ip') }}</dt>
            <dd>
              {{
                limit
                  ? t('gateway.policyValue', {
                      scope: row.range === 1 ? t('gateway.perIp') : t('gateway.global'),
                      n: row.total,
                    })
                  : row.ip
              }}
            </dd>
          </div>
          <div v-if="limit">
            <dt class="muted">{{ t('gateway.block') }}</dt>
            <dd>{{ row.blacklist ? t('gateway.blockHint') : t('gateway.noBlock') }}</dd>
          </div>
          <div>
            <dt class="muted">{{ t('gateway.validity') }}</dt>
            <dd>
              {{ form.start.replace('T', ' ') || t('gateway.unlimited') }} {{ t('gateway.to') }}
              {{ form.end.replace('T', ' ') || t('gateway.unlimited') }}
            </dd>
          </div>
        </template>
        <div>
          <dt class="muted">{{ t('common.description') }}</dt>
          <dd>{{ row.description || '—' }}</dd>
        </div>
      </dl>
    </template>
    <template v-else>
      <template v-if="route">
        <label>
          {{ t('gateway.routeId') }}
          <input
            v-model.trim="form.id"
            required
            maxlength="100"
            :readonly="action === 'edit'"
            :placeholder="t('gateway.immutable')"
          />
        </label>
        <label>
          {{ t('gateway.serviceName') }}
          <input
            v-model.trim="form.name"
            required
            maxlength="127"
            :placeholder="t('gateway.servicePlaceholder')"
          />
        </label>
        <p class="muted break-all">{{ t('gateway.target') }} · lb://{{ form.name }}</p>
        <label>
          {{ t('gateway.match') }}
          <input v-model.trim="form.paths" required :placeholder="t('gateway.pathsPlaceholder')" />
        </label>
        <div class="grid grid-cols-2 gap-3">
          <label>
            {{ t('gateway.order') }}
            <input
              v-model.number="form.order"
              type="number"
              required
              min="-2147483648"
              max="2147483647"
            />
          </label>
          <label>
            {{ t('gateway.strip') }}
            <input v-model.number="form.strip" type="number" min="0" max="99" required />
          </label>
        </div>
      </template>
      <template v-else>
        <label>
          {{ t('gateway.entryPath') }}
          <input v-model.trim="form.paths" required maxlength="255" placeholder="/orders/**" />
        </label>
        <div class="grid grid-cols-2 gap-3">
          <label>
            {{ t('gateway.method') }}
            <SelectMenu
              v-model="form.method"
              :options="
                textOptions(['ALL', 'GET', 'POST', 'PUT', 'DELETE', 'PATCH', 'HEAD', 'OPTIONS'])
              "
            />
          </label>
          <label>
            {{ t('systemAdmin.colStatus') }}
            <SelectMenu v-model="form.status" :options="statusOptions()" />
          </label>
          <template v-if="limit">
            <label>
              {{ t('gateway.range') }}
              <SelectMenu
                v-model="form.range"
                :options="[
                  { value: 0, label: t('gateway.global') },
                  { value: 1, label: t('gateway.perIp') },
                ]"
              />
            </label>
            <label>
              {{ t('gateway.threshold') }}
              <input v-model.number="form.total" required type="number" min="1" max="9999999" />
            </label>
          </template>
        </div>
        <label v-if="limit" class="choice">
          <UiCheckbox v-model="form.blacklist" />
          {{ t('gateway.blockHint') }}
        </label>
        <label v-else>
          {{ t('gateway.ip') }}
          <input v-model.trim="form.ip" required :placeholder="t('gateway.ipPlaceholder')" />
        </label>
        <label>
          {{ t('gateway.start') }}
          <input v-model="form.start" type="datetime-local" step="1" />
        </label>
        <label>
          {{ t('gateway.end') }}
          <input v-model="form.end" type="datetime-local" step="1" />
        </label>
        <p v-if="form.status" class="danger">{{ t('gateway.warning') }}</p>
      </template>
      <label>
        {{ t('common.description') }}
        <textarea v-model.trim="form.description" maxlength="200"></textarea>
      </label>
    </template>
  </Editor>
</template>
