<script setup lang="ts">
import { Check, ChevronRight, LogOut, MoreHorizontal } from 'lucide-vue-next';
import { computed, nextTick, ref, useId, watch } from 'vue';
import { useRoute } from 'vue-router';
import { locale, t } from '../i18n';
import { themePreference } from '../theme';
import { languages, themes } from './appearanceOptions';

defineProps<{ name: string; tenant: string }>();
const emit = defineEmits<{ navigate: []; logout: [] }>();
const route = useRoute();
const id = useId();
const trigger = ref<HTMLButtonElement>();
const panel = ref<HTMLElement>();
const open = ref(false);
const submenu = ref<string>();
const preferences = computed(() => [
  {
    key: 'theme',
    label: t('theme.appearance'),
    value: themePreference.value,
    options: themes.value,
  },
  { key: 'language', label: t('lang.menu'), value: locale.value, options: languages.value },
]);

function close(restore = false) {
  submenu.value = undefined;
  open.value = false;
  if (restore) trigger.value?.focus();
}

function outside(event: Event) {
  const node = event.target as Node;
  if (!panel.value?.contains(node) && !trigger.value?.contains(node)) close();
}

watch(open, (visible, _, cleanup) => {
  if (!visible) return;
  const drawer = trigger.value?.closest('dialog');
  const dismiss = () => close();
  document.addEventListener('pointerdown', outside, true);
  document.addEventListener('focusin', outside, true);
  drawer?.addEventListener('close', dismiss);
  cleanup(() => {
    document.removeEventListener('pointerdown', outside, true);
    document.removeEventListener('focusin', outside, true);
    drawer?.removeEventListener('close', dismiss);
  });
});
watch(
  () => route.fullPath,
  () => close(),
);

function show(last = false) {
  open.value = true;
  nextTick(() => {
    const items = panel.value?.querySelectorAll<HTMLElement>('[role=menuitem]');
    items?.[last ? items.length - 1 : 0]?.focus();
  });
}

function expand(key: string) {
  submenu.value = key;
  nextTick(() => panel.value?.querySelector<HTMLElement>('[aria-checked=true]')?.focus());
}

function hover(event: PointerEvent) {
  // Inline submenus move the rows below them. Only open side flyouts on hover.
  if (
    event.pointerType !== 'mouse' ||
    !panel.value ||
    getComputedStyle(panel.value).overflowY === 'auto'
  )
    return;
  const item = event.currentTarget as HTMLElement;
  submenu.value = item.dataset.preference;
  item.focus({ preventScroll: true });
}

function collapse() {
  panel.value?.querySelector<HTMLElement>('[aria-expanded=true]')?.focus();
  submenu.value = undefined;
}

function onKey(event: KeyboardEvent) {
  const item = event.target as HTMLElement;
  const key = event.key;
  const parent = item.dataset.preference;
  if (key === 'Escape') {
    if (submenu.value) collapse();
    else close(true);
  } else if (key === 'ArrowLeft' && submenu.value) collapse();
  else if (key === 'ArrowRight' && parent) expand(parent);
  else if (['ArrowUp', 'ArrowDown', 'Home', 'End'].includes(key)) {
    const nested = item.getAttribute('role') === 'menuitemradio';
    if (!nested) submenu.value = undefined;
    const items = Array.from(
      panel.value!.querySelectorAll<HTMLElement>(
        nested ? '[role=menuitemradio]' : '[role=menuitem]',
      ),
    );
    const index = items.indexOf(item);
    const next =
      key === 'Home'
        ? 0
        : key === 'End'
          ? items.length - 1
          : (index + (key === 'ArrowDown' ? 1 : -1) + items.length) % items.length;
    items[next]?.focus();
  } else return;
  event.preventDefault();
  event.stopPropagation();
}

function navigate() {
  close();
  emit('navigate');
}
</script>

<template>
  <footer class="sidebar-account">
    <div class="flex min-w-0 flex-1 items-center gap-2 p-2">
      <span class="avatar">{{ name.slice(0, 1) }}</span>
      <span class="min-w-0 flex-1">
        <span class="block truncate font-medium">{{ name }}</span>
        <span class="muted block truncate text-sm">{{ tenant }}</span>
      </span>
    </div>
    <button
      ref="trigger"
      type="button"
      class="icon"
      :aria-label="t('sidebar.userMenu')"
      :title="t('sidebar.userMenu')"
      aria-haspopup="menu"
      :aria-expanded="open"
      :aria-controls="open ? id : undefined"
      @click="open ? close(true) : show()"
      @keydown.down.prevent="show()"
      @keydown.up.prevent="show(true)"
      @keydown.esc="open && onKey($event)"
    >
      <MoreHorizontal class="size-4" />
    </button>
    <div
      v-if="open"
      :id="id"
      ref="panel"
      role="menu"
      :aria-label="t('sidebar.userMenu')"
      class="user-menu shadow-lg"
      @keydown="onKey"
    >
      <div v-for="pref in preferences" :key="pref.key" class="relative">
        <button
          type="button"
          role="menuitem"
          tabindex="-1"
          :data-preference="pref.key"
          aria-haspopup="menu"
          :aria-expanded="submenu === pref.key"
          @pointermove="hover"
          @click="expand(pref.key)"
        >
          {{ pref.label }}
          <span class="flex items-center gap-1 text-[var(--tertiary)]">
            {{ pref.options.find((o) => o.value === pref.value)?.label }}
            <ChevronRight class="opacity-70" />
          </span>
        </button>
        <div
          v-if="submenu === pref.key"
          role="menu"
          :aria-label="pref.label"
          class="user-menu shadow-lg"
        >
          <button
            v-for="option in pref.options"
            :key="option.value"
            type="button"
            role="menuitemradio"
            tabindex="-1"
            :aria-checked="pref.value === option.value"
            @click="
              option.apply();
              collapse();
            "
          >
            {{ option.label }}
            <Check v-if="pref.value === option.value" />
          </button>
        </div>
      </div>
      <div role="separator" />
      <RouterLink
        to="/account"
        role="menuitem"
        tabindex="-1"
        @pointermove="hover"
        @click="navigate"
      >
        {{ t('settings.profile') }}
      </RouterLink>
      <div role="separator" />
      <button
        type="button"
        role="menuitem"
        tabindex="-1"
        @pointermove="hover"
        @click="
          close();
          emit('logout');
        "
      >
        <LogOut class="size-4 text-[var(--icon)]" />
        {{ t('settings.logoutLabel') }}
      </button>
    </div>
  </footer>
</template>
