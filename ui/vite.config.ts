import { fileURLToPath, URL } from 'url'

import { viteConfig } from '@halo-dev/ui-plugin-bundler-kit/vite'
import { configDefaults } from 'vitest/config'

// Halo 2.28 起前端产物走 ESM：requires >= 2.26 时 bundler-kit 会自动选择 ESM，
// 并额外产出 ui-plugin.json（入口脚本 + 单一入口样式表），资源需放到 resources/main/ui。
export default viteConfig({
  manifestPath: '../src/main/resources/plugin.yaml',
  format: 'esm',
  targetHaloVersion: '2.28.0',
  vite: {
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
      },
    },

    // If you don't use Vitest, you can remove the following configuration
    test: {
      environment: 'jsdom',
      exclude: [...configDefaults.exclude, 'e2e/**'],
      root: fileURLToPath(new URL('./', import.meta.url)),
    },
  },
})
