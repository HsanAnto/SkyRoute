// @ts-check
const eslint = require('@eslint/js');
const { defineConfig } = require('eslint/config');
const tseslint = require('typescript-eslint');
const angular = require('angular-eslint');

const PLAIN_TEXT_ONLY =
  'Texts are shown only through normal bindings, which never read them as markup (NFR9.6).';

module.exports = defineConfig([
  {
    files: ['**/*.ts'],
    extends: [
      eslint.configs.recommended,
      tseslint.configs.recommended,
      tseslint.configs.stylistic,
      angular.configs.tsRecommended,
    ],
    processor: angular.processInlineTemplates,
    rules: {
      '@angular-eslint/directive-selector': [
        'error',
        {
          type: 'attribute',
          prefix: ['app', 'sr'],
          style: 'camelCase',
        },
      ],
      // `app-` for the shell, `sr-` for the components of the product (refined mockups).
      '@angular-eslint/component-selector': [
        'error',
        {
          type: 'element',
          prefix: ['app', 'sr'],
          style: 'kebab-case',
        },
      ],
      'no-restricted-syntax': [
        'error',
        {
          selector: 'MemberExpression[property.name=/^(innerHTML|outerHTML|insertAdjacentHTML)$/]',
          message: PLAIN_TEXT_ONLY,
        },
        {
          selector: 'MemberExpression[property.name=/^bypassSecurityTrust/]',
          message: PLAIN_TEXT_ONLY,
        },
      ],
    },
  },
  {
    files: ['**/*.html'],
    extends: [angular.configs.templateRecommended, angular.configs.templateAccessibility],
    rules: {
      'no-restricted-syntax': [
        'error',
        { selector: 'BoundAttribute[name=/^(innerHTML|outerHTML)$/i]', message: PLAIN_TEXT_ONLY },
      ],
    },
  },
]);
