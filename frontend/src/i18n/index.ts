import { createI18n } from 'vue-i18n';
import en from '../locales/en.json';
import zhCN from '../locales/zh-CN.json';

export type AppLocale = 'zh-CN' | 'en';
const key = 'aha.locale';

function readLocale(): AppLocale {
  try {
    if (localStorage.getItem(key) === 'zh-CN') return 'zh-CN';
  } catch {
    // Storage may be disabled.
  }
  return 'en';
}

export const i18n = createI18n({
  legacy: false,
  locale: readLocale(),
  fallbackLocale: 'en',
  messages: { 'zh-CN': zhCN, en },
});

export const { t, locale } = i18n.global;
document.documentElement.lang = locale.value;

export function setAppLocale(value: AppLocale) {
  locale.value = value;
  document.documentElement.lang = value;
  try {
    localStorage.setItem(key, value);
  } catch {
    // Keep the selected language for this page.
  }
}
