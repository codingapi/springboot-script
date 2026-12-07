import { ScriptApiError, jsonInit, request, unwrap } from './client';
import type {
    ExecuteRequest,
    Mode,
    PublishResult,
    SaveScriptRequest,
    ScriptSchema,
    ScriptTypeMeta,
    ScriptVO
} from './types';

/**
 * 脚本接口适配层：界面只依赖这个接口，不认识具体 URL。
 *
 *   modern —— /api/script/*，支持类型列表、草稿、发布、试运行
 *   legacy —— /api/groovy-script/*，只有 compile / getScript / getMetadata / save
 *
 * 能力差异用 features 表达，界面据此置灰按钮并说明原因。
 * 「旧接口没有某能力」是事实，不该在界面上被抹平成「都能用」。
 */
export interface ScriptFeatures {
    listTypes: boolean;
    draft: boolean;
    publish: boolean;
    execute: boolean;
}

export interface ScriptApi {
    readonly id: Mode;
    readonly name: string;
    readonly endpoint: string;
    readonly features: ScriptFeatures;
    listTypes(): Promise<ScriptTypeMeta[]>;
    load(key: string): Promise<ScriptVO>;
    schema(type: string | null, key: string | null): Promise<ScriptSchema | null>;
    save(form: SaveScriptRequest): Promise<ScriptVO>;
    saveDraft(form: SaveScriptRequest): Promise<ScriptVO>;
    publish(key: string): Promise<PublishResult>;
    compile(content: string): Promise<void>;
    execute(form: ExecuteRequest): Promise<unknown>;
}

// ---------------- 新接口 ----------------

const modern: ScriptApi = {
    id: 'modern',
    name: '新接口',
    endpoint: '/api/script/*',
    features: { listTypes: true, draft: true, publish: true, execute: true },

    async listTypes() {
        const data = unwrap<{ list?: ScriptTypeMeta[] }>(await request('/api/script/metadata'));
        return data?.list ?? [];
    },

    async load(key) {
        const data = unwrap<ScriptVO>(await request(`/api/script/${encodeURIComponent(key)}`));
        return { key: data.key, content: data.content ?? '' };
    },

    /** 新接口按 type 取 schema；type 未知（例如没挂到业务对象的旧脚本）时返回 null */
    async schema(type) {
        if (!type) {
            return null;
        }
        try {
            return unwrap<ScriptSchema>(await request(`/api/script/metadata/${encodeURIComponent(type)}/schema`));
        } catch {
            return null;
        }
    },

    async save(form) {
        const data = unwrap<ScriptVO>(await request('/api/script', jsonInit('POST', form)));
        return { key: data.key, content: data.content ?? '' };
    },

    async saveDraft(form) {
        const data = unwrap<ScriptVO>(await request('/api/script/draft', jsonInit('POST', form)));
        return { key: data.key, content: data.content ?? '' };
    },

    async publish(key) {
        return unwrap<PublishResult>(
            await request(`/api/script/${encodeURIComponent(key)}/publish`, jsonInit('POST'))
        );
    },

    async compile(content) {
        unwrap(await request('/api/script/compile', jsonInit('POST', { content, cache: false })));
    },

    async execute(form) {
        return unwrap(await request('/api/script/execute', jsonInit('POST', form)));
    }
};

// ---------------- 旧接口（兼容层） ----------------

const legacy: ScriptApi = {
    id: 'legacy',
    name: '旧接口',
    endpoint: '/api/groovy-script/*',
    features: { listTypes: false, draft: false, publish: false, execute: false },

    async listTypes() {
        return [];
    },

    async load(key) {
        const content = unwrap<string>(await request(`/api/groovy-script/getScript?key=${encodeURIComponent(key)}`));
        return { key, content: content == null ? '' : String(content) };
    },

    /** 旧接口以 key 为主键，元数据由 key 反查 meta_type 得到 */
    async schema(_type, key) {
        if (!key) {
            return null;
        }
        try {
            return unwrap<ScriptSchema>(await request(`/api/groovy-script/getMetadata?key=${encodeURIComponent(key)}`));
        } catch {
            return null;
        }
    },

    async save(form) {
        const key = form.key;
        if (!key) {
            throw new ScriptApiError('legacy.unsupported', '旧接口 /save 只改已存在的脚本（key 必填）');
        }
        unwrap(
            await request(
                '/api/groovy-script/save',
                jsonInit('POST', { key, script: form.content })
            )
        );
        return { key, content: form.content };
    },

    async saveDraft() {
        throw new ScriptApiError('legacy.unsupported', '旧接口没有草稿：/save 只改已存在的脚本');
    },

    async publish() {
        throw new ScriptApiError('legacy.unsupported', '旧接口没有发布：保存不会改变脚本状态');
    },

    async compile(content) {
        unwrap(await request('/api/groovy-script/compile', jsonInit('POST', { script: content, cache: false })));
    },

    async execute() {
        throw new ScriptApiError('legacy.unsupported', '旧接口没有 execute，请用订单上的「执行」按钮');
    }
};

export const scriptApi = (mode: Mode): ScriptApi => (mode === 'legacy' ? legacy : modern);

export const apiModes: Mode[] = ['modern', 'legacy'];
