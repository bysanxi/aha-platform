<script setup lang="ts" generic="T extends string | number | boolean | undefined">
import { computed, nextTick, ref, shallowRef, useId, watch } from 'vue';
import { ChevronDown } from 'lucide-vue-next';

defineOptions({ inheritAttrs: false });
const props = defineProps<{
  options: readonly { value: T; label: string; lang?: string }[];
  disabled?: boolean;
}>();
const model = defineModel<T>({ required: true });
const emit = defineEmits<{ change: [] }>();
const id = useId();
const trigger = ref<HTMLButtonElement>();
const menu = ref<HTMLElement>();
const target = shallowRef<HTMLElement>();
const open = computed(() => !!target.value);
const selected = computed(() =>
  props.options.findIndex((o) => String(o.value) === String(model.value)),
);
const active = ref(-1);
const keyboard = ref(false);
let prefix = '';
let lastKey = 0;

function close() {
  target.value = undefined;
  prefix = '';
}

function position() {
  const button = trigger.value;
  const list = menu.value;
  if (!button || !list) return;
  const rect = button.getBoundingClientRect();
  const below = window.innerHeight - rect.bottom - 12;
  const above = rect.top - 12;
  if (rect.bottom < 0 || rect.top > window.innerHeight) return close();
  list.style.minWidth = rect.width + 'px';
  const flip = below < Math.min(400, list.scrollHeight + 2) && above > below;
  list.style.maxHeight = Math.min(400, flip ? above : below) + 'px';
  list.style.top = (flip ? rect.top - list.offsetHeight - 4 : rect.bottom + 4) + 'px';
  list.style.left =
    Math.max(8, Math.min(rect.left, window.innerWidth - list.offsetWidth - 8)) + 'px';
}

function highlight(index: number) {
  active.value = Math.max(0, Math.min(index, props.options.length - 1));
  nextTick(() => menu.value?.children[active.value]?.scrollIntoView({ block: 'nearest' }));
}

function show(fromKeyboard = true) {
  if (!trigger.value || props.disabled || !props.options.length) return;
  keyboard.value = fromKeyboard;
  // A modal dialog makes content outside its subtree inert.
  target.value = trigger.value.closest('dialog') ?? document.body;
  nextTick(position);
  highlight(selected.value);
}

function pick(index: number) {
  const option = props.options[index];
  if (!option) return;
  close();
  trigger.value?.focus({ preventScroll: true });
  if (index !== selected.value) {
    model.value = option.value;
    emit('change');
  }
}

function onKey(event: KeyboardEvent) {
  const { key } = event;
  if (key === 'Tab') return close();
  if (key === 'Escape' && !open.value) return;
  if (event.ctrlKey || event.metaKey || event.isComposing) return;
  keyboard.value = true;
  if (key === 'Escape') close();
  else if (key === 'Enter' || key === ' ') {
    if (open.value) pick(active.value);
    else show();
  } else if (key === 'ArrowDown' || key === 'ArrowUp') {
    if (!open.value) show();
    else highlight(active.value + (key === 'ArrowDown' ? 1 : -1));
  } else if (key === 'Home' || key === 'End') {
    if (!open.value) show();
    highlight(key === 'Home' ? 0 : props.options.length - 1);
  } else if (key.length === 1) {
    if (!open.value) show();
    prefix = (event.timeStamp - lastKey < 600 ? prefix : '') + key.toLowerCase();
    lastKey = event.timeStamp;
    const index = props.options.findIndex((o) => o.label.trim().toLowerCase().startsWith(prefix));
    if (index >= 0) highlight(index);
  } else return;
  event.preventDefault();
  event.stopPropagation();
}

function outside(event: Event) {
  const node = event.target as Node;
  if (!trigger.value?.contains(node) && !menu.value?.contains(node)) close();
}

watch(open, (visible, _, cleanup) => {
  if (!visible) return;
  document.addEventListener('pointerdown', outside, true);
  document.addEventListener('focusin', outside, true);
  window.addEventListener('resize', position);
  window.addEventListener('scroll', position, true);
  cleanup(() => {
    document.removeEventListener('pointerdown', outside, true);
    document.removeEventListener('focusin', outside, true);
    window.removeEventListener('resize', position);
    window.removeEventListener('scroll', position, true);
  });
});
watch(() => props.disabled, close);
</script>

<template>
  <button
    v-bind="$attrs"
    :id="id"
    ref="trigger"
    type="button"
    class="select-trigger"
    role="combobox"
    :disabled="disabled || !options.length"
    aria-haspopup="listbox"
    :aria-expanded="open"
    :aria-controls="open ? id + '-list' : undefined"
    :aria-activedescendant="open ? id + '-' + active : undefined"
    @click="open ? close() : show(false)"
    @keydown="onKey"
  >
    <slot>
      <span class="truncate">{{ options[selected]?.label }}</span>
    </slot>
    <ChevronDown class="select-chevron" aria-hidden="true" />
  </button>
  <Teleport v-if="target" :to="target">
    <div
      :id="id + '-list'"
      ref="menu"
      class="select-menu"
      :class="{ keyboard }"
      role="listbox"
      :aria-labelledby="id"
      @pointermove="keyboard = false"
    >
      <div
        v-for="(option, index) in options"
        :id="id + '-' + index"
        :key="index"
        role="option"
        :lang="option.lang"
        :aria-selected="index === selected"
        :class="{ highlighted: index === active }"
        @pointermove="active = index"
        @mousedown.prevent
        @click="pick(index)"
      >
        <span>{{ option.label }}</span>
        <svg
          v-if="index === selected"
          fill="none"
          viewBox="0 0 24 24"
          stroke="currentColor"
          aria-hidden="true"
        >
          <path
            stroke-linecap="round"
            stroke-linejoin="round"
            stroke-width="2.5"
            d="M5 13l4 4L19 7"
          />
        </svg>
      </div>
    </div>
  </Teleport>
</template>
