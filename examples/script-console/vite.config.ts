import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

/**
 * 界面最终由 Spring Boot 应用托管在 `/console/` 下，所以 `base` 必须是相对路径：
 * 产物里写的是 `./assets/xxx.js`，换个 context-path 也不会 404。
 *
 * 开发时（npm run dev）用 Vite 的代理直连示例应用，避免跨域：
 *   VITE_API_TARGET=http://localhost:8082 npm run dev   # 指向 modern-example
 * 默认 8081（legacy-example）。
 */
export default defineConfig(({ mode }) => {
    const env = loadEnv(mode, process.cwd(), '');
    const target = env.VITE_API_TARGET || 'http://localhost:8081';

    return {
        base: './',
        plugins: [react()],
        server: {
            port: 5173,
            proxy: {
                '/api': { target, changeOrigin: true },
                '/demo': { target, changeOrigin: true }
            }
        },
        build: {
            outDir: 'dist',
            emptyOutDir: true,
            // 产物入库（离线 mvn 打包要用），关掉 sourcemap 免得仓库里多一份大文件
            sourcemap: false
        }
    };
});
