<script setup lang="ts">
import { t } from '../i18n';
import { onMounted, ref } from 'vue';

import { X } from 'lucide-vue-next';

import { ApiError, errorText } from '../api/http';

const props = defineProps<{
  blocked?: boolean;
  confirmText?: string;
  danger?: boolean;
  readonly?: boolean;
  submit?: () => Promise<unknown>;
  title: string;
  uncertain?: string;
}>();
const emit = defineEmits<{ close: []; saved: [message: string] }>();
const modal = ref<HTMLDialogElement>();
const busy = ref(false);
const error = ref('');
const unknown = ref(false);
onMounted(() => modal.value?.showModal());
function close() {
  if (busy.value) return;
  modal.value?.close();
  emit('close');
}
async function save() {
  if (props.readonly || !props.submit) return close();
  if (busy.value || props.blocked || unknown.value) return;
  busy.value = true;
  error.value = '';
  try {
    await props.submit();
    modal.value?.close();
    emit('saved', t('common.saved', { action: props.title }));
  } catch (error_) {
    unknown.value = !(error_ instanceof ApiError && error_.code < 500);
    error.value = unknown.value ? props.uncertain || t('common.uncertain') : errorText(error_);
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <dialog ref="modal" class="editor" aria-labelledby="editor-title" @cancel.prevent="close">
    <header class="flex items-center justify-between gap-3 border-b px-5 py-3">
      <h2 id="editor-title" class="break-all">{{ title }}</h2>
      <button
        class="icon"
        :aria-label="t('settings.privacyDialogClose')"
        :disabled="busy"
        @click="close"
      >
        <X />
      </button>
    </header>
    <form @submit.prevent="save">
      <div class="editor-body">
        <fieldset class="grid min-w-0 gap-4 p-5" :disabled="busy || unknown">
          <slot></slot>
        </fieldset>
      </div>
      <p v-if="error" class="danger shrink-0 break-all px-5 py-3 text-sm" role="alert">
        {{ error }}
      </p>
      <footer class="flex justify-end gap-2 border-t px-5 py-3">
        <button v-if="!readonly && submit" type="button" :disabled="busy" @click="close">
          {{ unknown ? t('settings.privacyDialogClose') : t('settings.cancel') }}
        </button>
        <button :class="danger ? 'destructive' : 'primary'" :disabled="busy || blocked || unknown">
          {{
            busy
              ? t('common.submitting')
              : confirmText ||
                (readonly || !submit ? t('settings.privacyDialogClose') : t('settings.save'))
          }}
        </button>
      </footer>
    </form>
  </dialog>
</template>
