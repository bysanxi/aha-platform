<script setup lang="ts">
import { t } from '../i18n';
import { ref } from 'vue';
import { KeyRound, Pencil } from 'lucide-vue-next';
import { changePassword, session, updateProfile } from '../auth/session';
import AppearanceControls from './AppearanceControls.vue';
import Editor from './Editor.vue';

const emit = defineEmits<{ passwordChanged: [] }>();
const editing = ref<'profile' | 'password'>();
const nickname = ref('');
const description = ref('');
const current = ref('');
const next = ref('');
const confirm = ref('');
const updated = ref(false);
function editProfile() {
  nickname.value = session.value?.user.nickname ?? '';
  description.value = session.value?.user.description ?? '';
  editing.value = 'profile';
  updated.value = false;
}
function close() {
  current.value = next.value = confirm.value = '';
  editing.value = undefined;
}
async function submit() {
  if (editing.value === 'password') {
    await changePassword(current.value, next.value, confirm.value, () => emit('passwordChanged'));
  } else {
    await updateProfile(nickname.value.trim(), description.value.trim());
    updated.value = true;
  }
}
</script>
<template>
  <template v-if="session">
    <h1>{{ t('settings.profile') }}</h1>
    <section>
      <div class="mb-3 flex items-center justify-between gap-3">
        <h2 class="text-base font-medium">{{ t('settings.info') }}</h2>
        <button @click="editProfile">
          <Pencil />
          {{ t('settings.editProfile') }}
        </button>
      </div>
      <p v-if="updated" role="status" class="muted">{{ t('settings.profileSaved') }}</p>
      <dl class="surface details">
        <div
          v-for="(value, label) in {
            [t('systemAdmin.colUsername')]: session.user.username,
            [t('systemAdmin.colNickName')]: session.user.nickname,
            [t('tenants.tenant')]: session.user.tenantName,
            [t('login.tenant')]: session.user.tenantCode,
            [t('systemAdmin.colEmail')]: session.user.email,
            [t('login.phone')]: session.user.mobile,
            [t('settings.bio')]: session.user.description,
          }"
          :key="label"
          class="px-4"
        >
          <dt class="muted shrink-0">{{ label }}</dt>
          <dd class="whitespace-pre-wrap break-all">{{ value || '—' }}</dd>
        </div>
      </dl>
    </section>
    <section class="mt-4">
      <h2 class="mb-3 text-base font-medium">{{ t('settings.security') }}</h2>
      <div class="surface flex flex-wrap items-center justify-between gap-4 p-4">
        <div>
          <p>{{ t('settings.password') }}</p>
          <p class="muted mt-1 text-sm">{{ t('settings.passwordHint') }}</p>
        </div>
        <button @click="editing = 'password'">
          <KeyRound />
          {{ t('settings.changePassword') }}
        </button>
      </div>
    </section>
    <section class="mt-4">
      <h2 class="mb-3 text-base font-medium">{{ t('theme.appearance') }}</h2>
      <AppearanceControls expanded />
    </section>
    <p v-if="!session.links.length" class="muted">{{ t('settings.noPages') }}</p>
    <Editor
      v-if="editing"
      :title="editing === 'profile' ? t('settings.editProfile') : t('settings.changePassword')"
      :submit="submit"
      :blocked="editing === 'profile' && !nickname.trim()"
      :confirm-text="editing === 'profile' ? t('settings.save') : t('settings.confirmChange')"
      @close="close"
      @saved="close"
    >
      <template v-if="editing === 'profile'">
        <label>
          {{ t('systemAdmin.colNickName') }}
          <input v-model="nickname" autocomplete="nickname" required maxlength="50" />
        </label>
        <label>
          {{ t('settings.bio') }}
          <textarea
            v-model="description"
            rows="4"
            maxlength="255"
            :placeholder="t('common.optional')"
          ></textarea>
        </label>
      </template>
      <template v-else>
        <label>
          {{ t('settings.currentPassword') }}
          <input
            v-model="current"
            type="password"
            autocomplete="current-password"
            required
            maxlength="64"
          />
        </label>
        <label>
          {{ t('settings.newPassword') }}
          <input
            v-model="next"
            type="password"
            autocomplete="new-password"
            required
            minlength="8"
            maxlength="64"
          />
          <small class="muted">
            {{ t('settings.requirements', { symbols: '@$!%*?&amp;' }) }}
          </small>
        </label>
        <label>
          {{ t('settings.confirmPassword') }}
          <input
            v-model="confirm"
            type="password"
            autocomplete="new-password"
            required
            maxlength="64"
          />
        </label>
      </template>
    </Editor>
  </template>
</template>
