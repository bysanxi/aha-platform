<script setup lang="ts">
import { MoreHorizontal, Trash2 } from 'lucide-vue-next';
import { nextTick, ref, useId, watch } from 'vue';
import { t } from '../i18n';

defineProps<{ name: string }>();
const emit = defineEmits<{ remove: [] }>();
const id = useId();
const trigger = ref<HTMLButtonElement>();
const panel = ref<HTMLElement>();
const open = ref(false);

function close(restore = false) {
  open.value = false;
  if (restore) trigger.value?.focus();
}
function outside(event: Event) {
  const target = event.target as Node;
  if (!trigger.value?.contains(target) && !panel.value?.contains(target)) close();
}
watch(open, async (visible, _, cleanup) => {
  if (!visible) return;
  await nextTick();
  const menu = panel.value;
  const rect = trigger.value?.getBoundingClientRect();
  if (!menu || !rect) return;
  const below = rect.bottom + 4;
  menu.style.top =
    (below + menu.offsetHeight < window.innerHeight ? below : rect.top - menu.offsetHeight - 4) +
    'px';
  menu.style.left = Math.max(8, rect.right - menu.offsetWidth) + 'px';
  menu.querySelector('button')?.focus({ preventScroll: true });
  const dismiss = () => close();
  document.addEventListener('pointerdown', outside, true);
  document.addEventListener('focusin', outside, true);
  window.addEventListener('scroll', dismiss, true);
  window.addEventListener('resize', dismiss);
  cleanup(() => {
    document.removeEventListener('pointerdown', outside, true);
    document.removeEventListener('focusin', outside, true);
    window.removeEventListener('scroll', dismiss, true);
    window.removeEventListener('resize', dismiss);
  });
});
</script>

<template>
  <button
    ref="trigger"
    class="icon"
    :aria-label="t('tree.more', { name })"
    aria-haspopup="menu"
    :aria-expanded="open"
    :aria-controls="open ? id : undefined"
    @click="open = !open"
    @keydown.down.prevent="open = true"
  >
    <MoreHorizontal />
  </button>
  <Teleport to="body">
    <div
      v-if="open"
      :id="id"
      ref="panel"
      class="user-menu tree-more shadow-lg"
      role="menu"
      :aria-label="t('tree.more', { name })"
      @keydown.esc.prevent="close(true)"
      @keydown.tab="close(true)"
    >
      <button
        role="menuitem"
        class="danger"
        @click="
          close(true);
          emit('remove');
        "
      >
        <Trash2 />
        {{ t('settings.delete') }}
      </button>
    </div>
  </Teleport>
</template>
