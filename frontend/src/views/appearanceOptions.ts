import { computed } from 'vue';
import { setAppLocale, t } from '../i18n';
import { setThemePreference } from '../theme';

export const languages = computed(() =>
  (['zh-CN', 'en'] as const).map((value) => ({
    value,
    lang: value,
    label: t(value === 'zh-CN' ? 'lang.zhCN' : 'lang.english'),
    apply: () => setAppLocale(value),
  })),
);

export const themes = computed(() =>
  (['light', 'dark', 'system'] as const).map((value) => ({
    value,
    label: t('theme.' + value),
    apply: () => setThemePreference(value),
  })),
);
