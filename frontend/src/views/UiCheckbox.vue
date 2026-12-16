<script setup lang="ts" generic="T extends boolean | (string | number)[]">
import { Check } from 'lucide-vue-next';

defineOptions({ inheritAttrs: false });
defineProps<{ value?: string | number }>();
const model = defineModel<T>({ required: true });
</script>

<template>
  <span class="checkbox">
    <input v-bind="$attrs" v-model="model" type="checkbox" :value="value ?? 'on'" />
    <span class="box" aria-hidden="true">
      <Check class="size-2.5 stroke-[3]" />
    </span>
  </span>
</template>

<style scoped>
.checkbox {
  position: relative;
  display: inline-flex;
  width: 16px;
  height: 16px;
  flex-shrink: 0;
}

.checkbox input {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  min-height: 0;
  margin: 0;
  opacity: 0;
  cursor: inherit;
}

.box {
  display: grid;
  width: 100%;
  height: 100%;
  place-items: center;
  border: 1px solid var(--border);
  border-radius: 4px;
  color: white;
  pointer-events: none;
  transition:
    background-color 150ms ease,
    border-color 150ms ease;
}

input:checked + .box {
  border-color: var(--focus);
  background-color: var(--focus);
}

input:not(:checked) + .box svg {
  visibility: hidden;
}

input:focus-visible + .box {
  box-shadow: 0 0 0 2px var(--checkbox-focus-ring);
}

input:disabled + .box {
  opacity: 0.45;
}

@media (forced-colors: active) {
  .checkbox input {
    opacity: 1;
  }

  .checkbox .box {
    display: none;
  }
}
</style>
