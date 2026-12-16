<script setup lang="ts">
import SelectMenu from './SelectMenu.vue';
import { t } from '../i18n';
import type { Id, User, UserFields } from '../api/users';

import { computed, onMounted, reactive, ref } from 'vue';

import { X } from 'lucide-vue-next';

import { ApiError, errorText } from '../api/http';
import { users } from '../api/users';

const props = defineProps<{
  action: 'add' | 'detail' | 'edit' | 'remove' | 'reset';
  orgs: { id: Id; label: string }[];
  user?: User;
}>();
const emit = defineEmits<{ close: []; saved: [text: string] }>();
const titles = {
  add: t('users.add'),
  edit: t('systemAdmin.editUser'),
  detail: t('users.detail'),
  reset: t('users.reset'),
  remove: t('users.delete'),
};
const initial = props.user;
const form = reactive({
  username: initial?.username || '',
  password: '',
  nickname: initial?.nickname || '',
  email: initial?.email || '',
  mobile: initial?.mobile || '',
  status: initial?.status ?? true,
  description: initial?.description || '',
  orgId: initial?.orgId ?? undefined,
  sex: initial?.sex ?? '0',
});
const organizationOptions = computed(() => {
  const options: { value: Id | undefined; label: string }[] = props.orgs.map((o) => ({
    value: o.id,
    label: o.label,
  }));
  if (!initial?.orgId) options.unshift({ value: undefined, label: t('users.noOrg') });
  else if (!options.some((o) => String(o.value) === String(initial.orgId))) {
    options.unshift({ value: initial.orgId, label: initial.orgName || t('users.originalOrg') });
  }
  return options;
});
const modal = ref<HTMLDialogElement>();
const saving = ref(false);
const error = ref('');
const temporary = ref('');
const confirming = ref(false);
onMounted(() => modal.value?.showModal());

function close() {
  if (saving.value) return;
  modal.value?.close();
  emit('close');
}

async function submit() {
  if (saving.value || temporary.value || props.action === 'detail') return;
  if (initial?.status && !form.status && !confirming.value) {
    confirming.value = true;
    return;
  }
  error.value = '';
  saving.value = true;
  try {
    const fields: UserFields = {
      nickname: form.nickname.trim(),
      mobile: form.mobile.trim(),
      orgId: form.orgId,
      sex: form.sex,
      status: form.status,
      email: form.email.trim() || undefined,
      description: form.description.trim(),
    };
    if (props.action === 'add') {
      await users.create({
        ...fields,
        username: form.username.trim(),
        password: form.password,
      });
    } else if (initial && props.action === 'edit') {
      await users.edit(initial.id, fields);
    } else if (initial && props.action === 'reset') {
      const result = await users.reset(initial.id);
      if (!result?.temporaryPassword) throw new Error(t('errors.reset'));
      temporary.value = result.temporaryPassword;
      return;
    } else if (initial && props.action === 'remove') {
      await users.remove(initial.id);
    } else return;
    modal.value?.close();
    emit('saved', t('common.saved', { action: titles[props.action] }));
  } catch (error_) {
    error.value =
      error_ instanceof ApiError && error_.code < 500 ? errorText(error_) : t('users.uncertain');
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <dialog ref="modal" class="editor" aria-labelledby="user-title" @cancel.prevent="close">
    <header class="flex items-center justify-between border-b px-5 py-3">
      <h2 id="user-title">{{ titles[action] }}</h2>
      <button
        class="icon"
        :disabled="saving"
        :aria-label="t('settings.privacyDialogClose')"
        @click="close"
      >
        <X />
      </button>
    </header>
    <div v-if="temporary" class="grid gap-4 p-5">
      <p>{{ t('users.temporaryHint') }}</p>
      <input :aria-label="t('users.temporary')" :value="temporary" readonly autocomplete="off" />
      <button class="primary justify-self-end" @click="close">{{ t('common.done') }}</button>
    </div>
    <form v-else @submit.prevent="submit">
      <div class="editor-body">
        <p v-if="action === 'remove' || action === 'reset'" class="break-all p-5">
          {{
            t(action === 'remove' ? 'users.confirmDelete' : 'users.confirmReset', {
              name: user?.nickname,
              username: user?.username,
            })
          }}
        </p>
        <fieldset
          v-else
          :disabled="saving || action === 'detail'"
          class="grid min-w-0 grid-cols-1 gap-4 p-5 sm:grid-cols-2"
        >
          <label>
            <span>{{ t('systemAdmin.colUsername') }}</span>
            <input
              v-model.trim="form.username"
              required
              minlength="4"
              maxlength="30"
              :disabled="action !== 'add'"
              autocomplete="off"
            />
          </label>
          <label>
            <span>{{ t('systemAdmin.colNickName') }}</span>
            <input v-model.trim="form.nickname" required minlength="2" maxlength="30" />
          </label>
          <label v-if="action === 'add'" class="sm:col-span-2">
            <span>{{ t('users.initialPassword') }}</span>

            <input
              v-model="form.password"
              type="password"
              autocomplete="new-password"
              required
              minlength="8"
              maxlength="30"
              pattern="(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*[^a-zA-Z0-9]).{8,30}"
            />
            <small class="muted">{{ t('users.requirements') }}</small>
          </label>
          <label>
            <span>{{ t('login.phone') }}</span>
            <input
              v-model.trim="form.mobile"
              type="tel"
              required
              pattern="1[0-9]{10}"
              maxlength="11"
            />
          </label>
          <label>
            <span>{{ t('systemAdmin.colEmail') }}</span>
            <input
              v-model.trim="form.email"
              type="email"
              maxlength="100"
              :required="!!initial?.email"
            />
          </label>
          <label>
            <span>{{ t('users.organization') }}</span>

            <SelectMenu v-model="form.orgId" :options="organizationOptions" />
          </label>
          <label>
            <span>{{ t('users.gender') }}</span>
            <SelectMenu
              v-model="form.sex"
              :options="[
                { value: '0', label: t('common.unknown') },
                { value: '1', label: t('users.male') },
                { value: '2', label: t('users.female') },
              ]"
            />
          </label>
          <label>
            <span>{{ t('systemAdmin.colStatus') }}</span>
            <SelectMenu
              v-model="form.status"
              @change="confirming = false"
              :options="[
                { value: true, label: t('common.enabled') },
                { value: false, label: t('common.disabled') },
              ]"
            />
          </label>
          <label class="sm:col-span-2">
            <span>{{ t('common.description') }}</span>
            <textarea v-model="form.description" maxlength="255" rows="2"></textarea>
          </label>
          <p v-if="action === 'detail'" class="muted sm:col-span-2">
            {{ t('users.created') }} {{ initial?.createTime || '—' }}
          </p>
        </fieldset>
      </div>
      <p v-if="confirming" class="danger shrink-0 break-all px-5 py-3 text-sm" role="alert">
        {{ t('users.disableHint') }}
      </p>
      <p v-if="error" class="danger shrink-0 break-all px-5 py-3 text-sm" role="alert">
        {{ error }}
      </p>
      <footer class="flex justify-end gap-2 border-t px-5 py-3">
        <button type="button" :disabled="saving" @click="close">
          {{ action === 'detail' ? t('settings.privacyDialogClose') : t('settings.cancel') }}
        </button>
        <button
          v-if="action !== 'detail'"
          class="primary"
          :class="{ destructive: action === 'remove' }"
          :disabled="saving"
        >
          {{
            saving
              ? t('common.submitting')
              : confirming
                ? t('users.confirmDisable')
                : action === 'remove'
                  ? t('common.confirmDelete')
                  : action === 'reset'
                    ? t('users.resetConfirm')
                    : t('settings.save')
          }}
        </button>
      </footer>
    </form>
  </dialog>
</template>
