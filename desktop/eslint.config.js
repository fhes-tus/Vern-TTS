import js from '@eslint/js';
import ts from 'typescript-eslint';
import hooks from 'eslint-plugin-react-hooks';
import refresh from 'eslint-plugin-react-refresh';
import globals from 'globals';
export default ts.config(
  { ignores: ['dist', '.tools', 'src-tauri', 'node_modules'] },
  js.configs.recommended,
  ...ts.configs.recommended,
  { files: ['tests/**/*.js'], languageOptions: { globals: globals.browser } },
  {
    files: ['**/*.{ts,tsx}'],
    languageOptions: { globals: { ...globals.browser, ...globals.node } },
    plugins: { 'react-hooks': hooks, 'react-refresh': refresh },
    rules: {
      'react-hooks/rules-of-hooks': 'error',
      // A page and the small things that belong to it share a file; the only cost is a full reload while developing.
      'react-refresh/only-export-components': 'off',
    },
  },
);
