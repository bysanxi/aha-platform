<script setup lang="ts">
import { Check, Copy } from 'lucide-vue-next';
import { onUnmounted, ref } from 'vue';
import { t } from '../i18n';
import MatchedText from './MatchedText.vue';

defineProps<{ value?: string; query: string }>();
const result = ref<'copied' | 'copyFailed'>();
let timeout: ReturnType<typeof setTimeout>;
async function copy(text: string) {
  try {
    await navigator.clipboard.writeText(text);
    result.value = 'copied';
  } catch {
    result.value = 'copyFailed';
  }
  clearTimeout(timeout);
  timeout = setTimeout(() => (result.value = undefined), 1800);
}
onUnmounted(() => clearTimeout(timeout));
</script>

<template>
  <button
    v-if="value"
    class="group relative max-w-full justify-start border-0 px-0 text-sm"
    :class="result === 'copyFailed' ? 'danger' : 'muted'"
    :title="value"
    :aria-label="t('tree.copy', { value })"
    @click="copy(value)"
  >
    <span v-if="result === 'copyFailed'">{{ t('tree.copyFailed') }}</span>
    <MatchedText v-else :text="value" :query="query" />
    <Check v-if="result === 'copied'" class="size-3" />
    <Copy v-else class="size-3 opacity-0 group-hover:opacity-100 group-focus-visible:opacity-100" />
    <span class="sr-only" role="status">{{ result ? t('tree.' + result) : '' }}</span>
  </button>
  <span v-else class="muted text-sm">—</span>
</template>
