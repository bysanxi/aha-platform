import { ref, watchEffect } from 'vue';

export type ThemePreference = 'dark' | 'light' | 'system';
export const themePreference = ref<ThemePreference>('dark');

export function initTheme() {
  try {
    const stored = localStorage.getItem('aha.theme');
    if (stored === 'light' || stored === 'system' || stored === 'dark')
      themePreference.value = stored;
  } catch {
    // Use the default theme when storage is disabled.
  }
  const media = matchMedia('(prefers-color-scheme: dark)');
  const systemDark = ref(media.matches);
  const onChange = () => {
    systemDark.value = media.matches;
  };
  media.addEventListener('change', onChange);
  const stop = watchEffect(() => {
    const dark =
      themePreference.value === 'system' ? systemDark.value : themePreference.value === 'dark';
    document.documentElement.classList.toggle('dark', dark);
    document.documentElement.style.colorScheme = dark ? 'dark' : 'light';
    document
      .querySelector('meta[name="theme-color"]')
      ?.setAttribute('content', dark ? '#141414' : '#f7f7f7');
  });
  if (import.meta.hot)
    import.meta.hot.dispose(() => {
      stop();
      media.removeEventListener('change', onChange);
    });
}

export function setThemePreference(value: ThemePreference) {
  themePreference.value = value;
  try {
    localStorage.setItem('aha.theme', value);
  } catch {
    // The current page still reflects the selected theme.
  }
}
