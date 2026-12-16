import ts from '@typescript-eslint/eslint-plugin';
import parser from '@typescript-eslint/parser';
import vue from 'eslint-plugin-vue';
import vueParser from 'vue-eslint-parser';

export default [
  { ignores: ['dist/**', 'node_modules/**'] },
  ...vue.configs['flat/essential'],
  {
    files: ['**/*.{ts,mts,vue}'],
    languageOptions: { parser, parserOptions: { sourceType: 'module' } },
    plugins: { '@typescript-eslint': ts },
    rules: { ...ts.configs.recommended.rules },
  },
  {
    files: ['**/*.vue'],
    languageOptions: { parser: vueParser, parserOptions: { parser } },
    rules: { 'vue/multi-word-component-names': 'off' },
  },
];
