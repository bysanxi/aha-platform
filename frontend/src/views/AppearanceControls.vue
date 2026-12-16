<script setup lang="ts">
import SelectMenu from './SelectMenu.vue';
import { languages, themes } from './appearanceOptions';
import { computed } from 'vue';
import { Languages, Monitor, Moon, Sun } from 'lucide-vue-next';
import { locale, setAppLocale, t } from '../i18n';
import { setThemePreference, themePreference } from '../theme';

defineProps<{ expanded?: boolean }>();
const language = computed({ get: () => locale.value, set: setAppLocale });
const theme = computed({ get: () => themePreference.value, set: setThemePreference });
</script>
<template>
  <div :class="expanded ? 'surface appearance-settings' : 'appearance-controls'">
    <label :title="t('lang.menu')">
      <Languages />
      <span class="text-sm">{{ t(expanded ? 'lang.menu' : 'lang.short') }}</span>
      <SelectMenu v-model="language" :aria-label="t('lang.menu')" :options="languages" />
    </label>
    <label :title="t('settings.theme')">
      <Sun v-if="theme === 'light'" />
      <Moon v-else-if="theme === 'dark'" />
      <Monitor v-else />
      <span v-if="expanded" class="text-sm">{{ t('settings.theme') }}</span>
      <SelectMenu v-model="theme" :aria-label="t('settings.theme')" :options="themes" />
    </label>
  </div>
</template>
