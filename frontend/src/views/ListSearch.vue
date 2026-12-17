<script setup lang="ts">
import { Search, X } from 'lucide-vue-next';
import { computed, nextTick, onUnmounted, ref, useId } from 'vue';
import { t } from '../i18n';

const props = defineProps<{
  label: string;
  placeholder?: string;
  secondaryLabel?: string;
  delay?: number;
  keepOpen?: boolean;
}>();
const emit = defineEmits<{ search: [] }>();
const keyword = defineModel<string>({ required: true });
const secondary = defineModel<string>('secondary', { default: '' });
const expanded = ref(false);
const input = ref<HTMLInputElement>();
const trigger = ref<HTMLButtonElement>();
const panelId = useId();
const hasText = computed(() => !!(keyword.value.trim() || secondary.value.trim()));
const open = computed(() => expanded.value || hasText.value || props.keepOpen);
let timer: ReturnType<typeof setTimeout> | undefined;

function submit() {
  clearTimeout(timer);
  emit('search');
}

function schedule(event: Event) {
  if (!props.delay || (event instanceof InputEvent && event.isComposing)) return;
  clearTimeout(timer);
  timer = setTimeout(submit, props.delay);
}

function clear() {
  expanded.value = true;
  input.value?.focus();
  keyword.value = '';
  secondary.value = '';
  submit();
}

function toggle() {
  if (open.value && !hasText.value && !props.keepOpen) {
    expanded.value = false;
    trigger.value?.focus();
    return;
  }
  expanded.value = true;
  void nextTick(() => input.value?.focus());
}

function onFocusOut(event: FocusEvent) {
  const panel = event.currentTarget as HTMLElement;
  if (panel.contains(event.relatedTarget as Node | null)) return;
  if (!hasText.value && !props.keepOpen) expanded.value = false;
}

function onEscape(event: KeyboardEvent) {
  if (!open.value || event.defaultPrevented) return;
  event.preventDefault();
  event.stopPropagation();
  if (!hasText.value && !props.keepOpen) expanded.value = false;
  trigger.value?.focus();
}

function onEnter(event: KeyboardEvent) {
  if (event.isComposing) return;
  event.preventDefault();
  submit();
}

onUnmounted(() => clearTimeout(timer));
</script>

<template>
  <div
    class="list-search"
    :class="{ expanded: open, 'list-search-pair': secondaryLabel }"
    @focusout="onFocusOut"
    @keydown.esc="onEscape"
  >
    <button
      ref="trigger"
      type="button"
      :aria-label="label"
      :aria-expanded="!!open"
      :aria-controls="panelId"
      @mousedown="open && $event.preventDefault()"
      @click="toggle"
    >
      <Search class="size-4" aria-hidden="true" />
    </button>
    <div v-show="open" :id="panelId" class="search-fields">
      <div v-if="$slots.prefix" class="search-field-picker">
        <slot name="prefix" />
      </div>
      <input
        ref="input"
        v-model="keyword"
        type="search"
        :aria-label="placeholder || label"
        :placeholder="placeholder || label"
        @input="schedule"
        @compositionend="schedule"
        @keydown.enter="onEnter"
      />
      <input
        v-if="secondaryLabel"
        v-model="secondary"
        type="search"
        :aria-label="secondaryLabel"
        :placeholder="secondaryLabel"
        @input="schedule"
        @compositionend="schedule"
        @keydown.enter="onEnter"
      />
      <button
        v-if="hasText"
        type="button"
        class="clear"
        :aria-label="t('common.clearSearch')"
        @click="clear"
      >
        <X class="size-3.5" aria-hidden="true" />
      </button>
    </div>
  </div>
</template>

<style scoped>
.list-search {
  --search-height: 28px;
  --search-width: 16rem;
  display: flex;
  width: var(--search-height);
  min-width: var(--search-height);
  max-width: 100%;
  height: var(--search-height);
  align-items: center;
  overflow: hidden;
  border-radius: 6px;
  transition:
    width 200ms ease-out,
    background-color 200ms ease-out;
}

.list-search.expanded {
  width: var(--search-width);
  background: var(--soft);
}

.list-search-pair {
  --search-width: 21rem;
}

.list-search > button,
.list-search .clear {
  width: var(--search-height);
  height: var(--search-height);
  padding: 0;
  flex: none;
  border: 0;
  color: var(--icon);
}

.list-search > button:hover,
.list-search .clear:hover {
  color: var(--text);
}

.list-search > button:focus-visible,
.list-search .clear:focus-visible {
  outline-offset: -2px;
}

.search-fields {
  display: flex;
  align-items: center;
  height: 100%;
  min-width: 0;
  flex: 1;
}

.search-field-picker {
  display: flex;
  align-items: center;
  border-inline-end: 1px solid var(--border);
  padding-inline-end: 4px;
}

.search-field-picker :deep(.select-trigger) {
  border: 0;
  height: var(--search-height);
  color: var(--muted);
  background: transparent;
}

.search-field-picker :deep(.select-trigger:focus-visible) {
  outline: 2px solid var(--focus);
  outline-offset: -2px;
}

.list-search input {
  align-self: stretch;
  min-height: 0;
  min-width: 0;
  flex: 1 1 0;
  padding: 0 8px 0 0;
  border: 0;
  border-radius: 0;
  background: transparent;
  font-size: 14px;
  line-height: 20px;
  outline: none;
}

.search-field-picker + input,
.list-search input + input {
  padding-inline-start: 8px;
}

.list-search input + input {
  border-inline-start: 1px solid var(--border);
}

.list-search input::-webkit-search-cancel-button {
  display: none;
}

@media (max-width: 639px) {
  .list-search.expanded {
    width: 100%;
  }
}

@media (pointer: coarse) {
  .list-search {
    --search-height: 44px;
  }
}

@supports (-webkit-touch-callout: none) {
  .list-search input {
    font-size: 16px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .list-search {
    transition: none;
  }
}
</style>
