<script setup lang="ts">
import SelectMenu from './SelectMenu.vue';
import { t } from '../i18n';
import { computed } from 'vue';
const props = defineProps<{ current: number; total: number }>();
const size = defineModel<number>('size', { required: true });
const emit = defineEmits<{ page: [value: number] }>();
const pages = computed(() => Math.max(1, Math.ceil(props.total / size.value)));
</script>
<template>
  <div class="pagination">
    <div class="flex items-center gap-2">
      <SelectMenu
        v-model="size"
        :aria-label="t('tasks.size')"
        @change="emit('page', 1)"
        :options="[10, 20, 50].map((value) => ({ value, label: String(value) }))"
      >
        <span class="tabular-nums">{{ t('watchlistPage.pageSize', { n: size }) }}</span>
      </SelectMenu>
      <span class="muted" aria-live="polite">
        {{
          t('tasks.showing', {
            start: total ? (current - 1) * size + 1 : 0,
            end: Math.min(current * size, total),
            total,
          })
        }}
      </span>
    </div>
    <div class="flex items-center gap-2">
      <button
        :aria-label="t('tasks.prevPage')"
        :disabled="current <= 1"
        @click="emit('page', current - 1)"
      >
        {{ t('tasks.prevPage') }}
      </button>
      <span class="muted px-2">{{ current }} / {{ pages }}</span>
      <button
        :aria-label="t('tasks.nextPage')"
        :disabled="current >= pages"
        @click="emit('page', current + 1)"
      >
        {{ t('tasks.nextPage') }}
      </button>
    </div>
  </div>
</template>
