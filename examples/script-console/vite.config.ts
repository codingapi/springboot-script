import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

/**
 * 界面最终由 Spring Boot 应用托管在 `/console/` 下，所以 `base` 必须是相对路径：
 * 产物里写的是 `./assets/xxx.js`，换个 context-path 也不会 404。
 *
 * 开发时（npm run dev）用 Vite 的代理直连示例应用，避免跨域：
 *   VITE_API_TARGET=http://localhost:8091 npm run dev   # 指向换了端口的另一个示例
 * 默认 8090（两个示例的端口都是 8090，同一时刻只起一个）。
 */
export default defineConfig(({ mode }) => {
    const env = loadEnv(mode, process.cwd(), '');
    const target = env.VITE_API_TARGET || 'http://localhost:8090';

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
            sourcemap: false,
            /*
               编辑器（@coding-script/script-engine + CodeMirror 6）单独成块：
               它是这个界面里唯一的重量级依赖（min 约 600KB / gzip 约 190KB），
               拆出去后首屏只加载外壳，编辑器那块用 React.lazy 按需取。
               不拆的话只有一个 790KB 的 chunk，Vite 会一直报体积警告，
               而且每次改外壳代码都会让整个编辑器的缓存失效。
            */
            rollupOptions: {
                output: {
                    manualChunks(id) {
                        if (!id.includes('node_modules')) {
                            return undefined;
                        }
                        if (
                            id.includes('@codemirror') ||
                            id.includes('@coding-script') ||
                            id.includes('@lezer')
                        ) {
                            return 'editor';
                        }
                        if (id.includes('react')) {
                            return 'react';
                        }
                        return undefined;
                    }
                }
            },
            // 编辑器块本身就有 600KB 上下，这个阈值只用来消掉「无法再优化」的噪音
            chunkSizeWarningLimit: 800
        }
    };
});
