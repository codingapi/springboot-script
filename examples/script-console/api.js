/**
 * 接口适配层：一套界面，两种后端契约。
 *
 * 差异只在下面两个对象里，界面代码不关心 /api/script 与 /api/groovy-script 的区别：
 *   modern —— 新接口，一个 type 一份元数据，支持草稿 / 发布 / 试运行
 *   legacy —— 旧接口，元数据按 key 反查，只有 compile / getScript / getMetadata / save
 *
 * 两种接口的响应信封是同一套（{success, errCode, errMessage, data}，失败也是 HTTP 200），
 * 所以 unwrap 可以共用 —— 这也是新旧前端能共用错误处理逻辑的原因。
 */
(function (global) {
    'use strict';

    class ScriptApiError extends Error {
        constructor(code, message) {
            super(message || code || '请求失败');
            this.name = 'ScriptApiError';
            this.code = code || null;
        }
    }

    /** 拆信封：success=false 一律抛错，界面统一走 catch 展示 */
    function unwrap(payload) {
        if (payload && typeof payload === 'object' && 'success' in payload) {
            if (payload.success === false) {
                throw new ScriptApiError(payload.errCode, payload.errMessage);
            }
            return payload.data;
        }
        return payload;
    }

    async function call(url, options) {
        const response = await fetch(url, Object.assign({
            headers: { 'Content-Type': 'application/json' }
        }, options || {}));

        if (!response.ok) {
            throw new ScriptApiError('http.' + response.status, 'HTTP ' + response.status + ' ' + url);
        }
        const text = await response.text();
        if (!text) {
            return null;
        }
        try {
            return JSON.parse(text);
        } catch (e) {
            throw new ScriptApiError('http.non-json', '响应不是 JSON：' + text.slice(0, 200));
        }
    }

    const json = (method, body) => ({
        method,
        body: body === undefined ? undefined : JSON.stringify(body)
    });

    // ---------------- 新接口 ----------------

    const modern = {
        id: 'modern',
        name: '新接口',
        features: { listTypes: true, draft: true, publish: true, execute: true },

        async listTypes() {
            const data = unwrap(await call('/api/script/metadata'));
            return data && data.list ? data.list : [];
        },

        async load(key) {
            const data = unwrap(await call('/api/script/' + encodeURIComponent(key)));
            return { key: data.key, content: data.content };
        },

        /** 新接口按 type 取编辑器 schema；type 未知时返回 null（例如没挂到业务对象上的老脚本） */
        async schema(type) {
            if (!type) {
                return null;
            }
            try {
                return unwrap(await call('/api/script/metadata/' + encodeURIComponent(type) + '/schema'));
            } catch (e) {
                return null;
            }
        },

        async save(request) {
            const data = unwrap(await call('/api/script', json('POST', request)));
            return { key: data.key, content: data.content };
        },

        async saveDraft(request) {
            const data = unwrap(await call('/api/script/draft', json('POST', request)));
            return { key: data.key, content: data.content };
        },

        async publish(key) {
            return unwrap(await call('/api/script/' + encodeURIComponent(key) + '/publish', json('POST')));
        },

        async compile(content) {
            unwrap(await call('/api/script/compile', json('POST', { content, cache: false })));
            return true;
        },

        async execute(request) {
            return unwrap(await call('/api/script/execute', json('POST', request)));
        }
    };

    // ---------------- 旧接口 ----------------

    const legacy = {
        id: 'legacy',
        name: '旧接口',
        features: { listTypes: false, draft: false, publish: false, execute: false },

        async listTypes() {
            return [];
        },

        async load(key) {
            const content = unwrap(await call('/api/groovy-script/getScript?key=' + encodeURIComponent(key)));
            return { key, content: content == null ? '' : String(content) };
        },

        /** 旧接口以 key 为主键，元数据由 key 反查 meta_type 得到 */
        async schema(type, key) {
            try {
                return unwrap(await call('/api/groovy-script/getMetadata?key=' + encodeURIComponent(key)));
            } catch (e) {
                return null;
            }
        },

        async save(request) {
            unwrap(await call('/api/groovy-script/save', json('POST', {
                key: request.key,
                script: request.content
            })));
            return { key: request.key, content: request.content };
        },

        async saveDraft() {
            throw new ScriptApiError('legacy.unsupported', '旧接口没有草稿：/save 只改已存在的脚本');
        },

        async publish() {
            throw new ScriptApiError('legacy.unsupported', '旧接口没有发布：保存不会改变脚本状态');
        },

        async compile(content) {
            unwrap(await call('/api/groovy-script/compile', json('POST', { script: content, cache: false })));
            return true;
        },

        async execute() {
            throw new ScriptApiError('legacy.unsupported', '旧接口没有 execute，请用订单上的「执行」按钮');
        }
    };

    // ---------------- 业务接口（示例自己的，两个应用同形） ----------------

    const demo = {
        listOrders: () => call('/demo/orders'),
        createOrder: (body) => call('/demo/orders', json('POST', body)),
        changeOrderScript: (id, script) => call('/demo/orders/' + id + '/script', json('PUT', { script })),
        runOrder: (id, operator) =>
            call('/demo/orders/' + id + '/run?operator=' + encodeURIComponent(operator || 'demo'), json('POST'))
    };

    global.ScriptApi = { modern, legacy, demo, ScriptApiError, forMode: (mode) => (mode === 'legacy' ? legacy : modern) };
})(window);
