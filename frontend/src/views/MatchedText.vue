<script setup lang="ts">
import { computed } from 'vue';

const props = defineProps<{ text: string; query: string }>();
const start = computed(() => (props.query ? props.text.toLowerCase().indexOf(props.query) : -1));
const end = computed(() => start.value + props.query.length);
</script>

<template>
  <span v-if="start < 0" class="truncate">{{ text }}</span>
  <span v-else class="truncate">
    {{ text.slice(0, start) }}
    <mark>{{ text.slice(start, end) }}</mark>
    {{ text.slice(end) }}
  </span>
</template>

<style scoped>
mark {
  color: inherit;
  background: color-mix(in srgb, #eab308 28%, transparent);
  border-radius: 2px;
}
</style>
