<script setup lang="ts">
import { Search } from 'lucide-vue-next';
import { nextTick, ref, useId } from 'vue';

defineProps<{ label: string }>();
const keyword = defineModel<string>({ required: true });
const expanded = ref(false);
const input = ref<HTMLInputElement>();
const trigger = ref<HTMLButtonElement>();
const inputId = useId();

function toggle() {
  if (expanded.value && !keyword.value.trim()) {
    expanded.value = false;
    trigger.value?.focus();
    return;
  }
  expanded.value = true;
  void nextTick(() => input.value?.focus());
}

function onFocusOut(event: FocusEvent) {
  const panel = event.currentTarget as HTMLElement;
  if (!keyword.value.trim() && !panel.contains(event.relatedTarget as Node | null)) {
    expanded.value = false;
  }
}

function onEscape(event: KeyboardEvent) {
  if (!expanded.value) return;
  event.preventDefault();
  event.stopPropagation();
  if (!keyword.value.trim()) expanded.value = false;
  trigger.value?.focus();
}
</script>

<template>
  <div class="list-search" :class="{ expanded }" @focusout="onFocusOut" @keydown.esc="onEscape">
    <button
      ref="trigger"
      type="button"
      :aria-label="label"
      :aria-expanded="expanded"
      :aria-controls="inputId"
      @mousedown="expanded && $event.preventDefault()"
      @click="toggle"
    >
      <Search class="size-4" aria-hidden="true" />
    </button>
    <input
      v-show="expanded"
      :id="inputId"
      ref="input"
      v-model="keyword"
      type="search"
      :aria-label="label"
      :placeholder="label"
    />
  </div>
</template>

<style scoped>
.list-search {
  --search-height: 28px;
  display: flex;
  width: var(--search-height);
  min-width: var(--search-height);
  height: var(--search-height);
  align-items: center;
  overflow: hidden;
  border-radius: 6px;
  transition:
    width 200ms ease-out,
    background-color 200ms ease-out;
}

.list-search.expanded {
  width: 16rem;
  background: var(--soft);
}

.list-search button {
  width: var(--search-height);
  height: var(--search-height);
  padding: 0;
  flex: none;
  border: 0;
  color: var(--icon);
}

.list-search button:hover {
  color: var(--text);
}

.list-search button:focus-visible {
  outline-offset: -2px;
}

.list-search input {
  align-self: stretch;
  flex: 1;
  padding: 0 8px 0 0;
  border: 0;
  border-radius: 0;
  background: transparent;
  outline: none;
}

@media (pointer: coarse) {
  .list-search {
    --search-height: 44px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .list-search {
    transition: none;
  }
}
</style>
