<script setup lang="ts">
import { t } from '../i18n';
import { nextTick, reactive, ref } from 'vue';

import { Building2, Eye, EyeOff, Layers, LockKeyhole, UserRound } from 'lucide-vue-next';

import AppearanceControls from './AppearanceControls.vue';
import { errorText } from '../api/http';
import { login } from '../auth/session';

defineProps<{ notice: string }>();
const emit = defineEmits<{ submit: [] }>();
const fields = reactive({ tenantCode: '', username: '', password: '' });
const visible = ref(false);
const busy = ref(false);
const attempted = ref(false);
const error = ref('');

async function submit(event: SubmitEvent) {
  if (busy.value) return;
  emit('submit');
  attempted.value = true;
  error.value = '';
  if (!fields.tenantCode || !fields.username || !fields.password) {
    const form = event.currentTarget as HTMLFormElement;
    await nextTick();
    form.querySelector<HTMLInputElement>('input[aria-invalid="true"]')?.focus();
    return;
  }
  busy.value = true;
  try {
    await login(fields);
  } catch (error_) {
    error.value = errorText(error_);
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <header class="flex h-14 items-center gap-2 border-b px-4 font-semibold md:px-6">
    <Layers />
    Aha Platform
    <AppearanceControls class="ml-auto font-normal" />
  </header>
  <main class="mx-auto w-full max-w-md px-4 py-10 md:px-0 md:py-12">
    <h1 class="text-2xl font-semibold tracking-tight">{{ t('login.title') }}</h1>
    <p class="muted mt-2 text-sm leading-relaxed">{{ t('login.hint') }}</p>
    <p v-if="notice && !error" class="mt-3 text-sm text-[var(--positive)]" role="status">
      {{ notice }}
    </p>
    <form
      class="login mt-8 grid gap-4 rounded-xl border p-6 shadow-sm md:p-8"
      novalidate
      @submit.prevent="submit"
    >
      <label>
        <span>{{ t('login.tenant') }}</span>
        <span class="login-field">
          <Building2 />
          <input
            v-model.trim="fields.tenantCode"
            :aria-invalid="attempted && !fields.tenantCode"
            :placeholder="t('login.tenantPlaceholder')"
            autocomplete="organization"
            required
          />
        </span>
        <small v-if="attempted && !fields.tenantCode" class="danger" role="alert">
          {{ t('login.tenantPlaceholder') }}
        </small>
      </label>
      <label>
        <span>{{ t('login.username') }}</span>
        <span class="login-field">
          <UserRound />
          <input
            v-model.trim="fields.username"
            :aria-invalid="attempted && !fields.username"
            :placeholder="t('login.usernamePlaceholder')"
            autocomplete="username"
            required
          />
        </span>
        <small v-if="attempted && !fields.username" class="danger" role="alert">
          {{ t('login.usernamePlaceholder') }}
        </small>
      </label>
      <div>
        <div class="relative">
          <label>
            <span>{{ t('login.password') }}</span>
            <span class="login-field">
              <LockKeyhole />
              <input
                v-model="fields.password"
                :aria-invalid="attempted && !fields.password"
                :type="visible ? 'text' : 'password'"
                :placeholder="t('login.passwordPlaceholder')"
                class="pr-12"
                autocomplete="current-password"
                required
              />
            </span>
          </label>
          <button
            type="button"
            class="icon absolute bottom-0 right-0 h-10 w-10"
            :aria-label="visible ? t('login.hidePassword') : t('login.showPassword')"
            @click="visible = !visible"
          >
            <EyeOff v-if="visible" />
            <Eye v-else />
          </button>
        </div>
        <small v-if="attempted && !fields.password" class="danger mt-1.5 block" role="alert">
          {{ t('login.passwordPlaceholder') }}
        </small>
      </div>
      <p v-if="error" class="danger text-sm" role="alert">{{ error }}</p>
      <button class="primary" :disabled="busy">
        {{ busy ? t('login.submitting') : t('login.submit') }}
      </button>
    </form>
  </main>
</template>
