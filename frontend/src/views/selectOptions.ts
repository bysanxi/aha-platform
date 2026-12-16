import { t } from '../i18n';

export function numericOptions(labels: Record<number, string>) {
  return Object.entries(labels).map(([key, label]) => ({ value: Number(key), label }));
}

export function textOptions(values: string[]) {
  return values.map((value) => ({ value, label: value }));
}

export function statusOptions() {
  return [
    { value: true, label: t('common.enable') },
    { value: false, label: t('common.disable') },
  ];
}
