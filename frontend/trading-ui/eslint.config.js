import js from '@eslint/js';
import globals from 'globals';
import reactHooks from 'eslint-plugin-react-hooks';
import reactRefresh from 'eslint-plugin-react-refresh';
import tseslint from 'typescript-eslint';
import { defineConfig, globalIgnores } from 'eslint/config';

// Module boundaries: pages -> features -> components, lib, utils.
const featureInternals = {
  group: ['@/features/*/*'],
  message: "Import from '@/features/<name>', the public API of the feature.",
};
const otherFeatures = {
  group: ['@/features/*'],
  message: 'Only pages use features. Inside a feature use relative paths.',
};
const pages = {
  group: ['@/pages/*'],
  message: 'Nothing depends on pages except App.tsx.',
};

// A relative path can also leave a feature. How many '../' that takes depends on how deep the file is:
// one in features/users/devUsers.ts, three in features/users/components/UserSwitcher/UserSwitcher.tsx.
const featureFiles = [0, 1, 2, 3].map((depth) => ({
  files: [`src/features/*/${'*/'.repeat(depth)}*.{ts,tsx}`],
  rules: {
    'no-restricted-imports': [
      'error',
      {
        patterns: [
          otherFeatures,
          pages,
          {
            regex: `^(\\.\\./){${depth}}\\.\\.(/|$)`,
            message: "Relative paths must stay inside the feature. Use '@/...' for shared code.",
          },
        ],
      },
    ],
  },
}));

export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      js.configs.recommended,
      tseslint.configs.recommended,
      reactHooks.configs.flat.recommended,
      reactRefresh.configs.vite,
    ],
    languageOptions: {
      globals: globals.browser,
    },
    rules: { 'no-restricted-imports': ['error', { patterns: [featureInternals] }] },
  },
  {
    files: ['src/{components,lib,utils}/**'],
    rules: { 'no-restricted-imports': ['error', { patterns: [otherFeatures, pages] }] },
  },
  ...featureFiles,
]);
