import type { Envelope } from './types';

/**
 * 请求与信封处理。
 *
 * 新旧接口的信封是同一套，所以这里可以共用 —— 这也是「一套界面两个后端」成立的前提。
 */
export class ScriptApiError extends Error {
    readonly code: string | null;

    constructor(code: string | null, message?: string) {
        super(message || code || '请求失败');
        this.name = 'ScriptApiError';
        this.code = code;
    }
}

/** 拆信封：success=false 一律抛错，界面统一走 catch */
export function unwrap<T>(payload: unknown): T {
    if (payload !== null && typeof payload === 'object' && 'success' in payload) {
        const envelope = payload as Envelope<T>;
        if (envelope.success === false) {
            throw new ScriptApiError(envelope.errCode ?? null, envelope.errMessage ?? undefined);
        }
        return envelope.data as T;
    }
    return payload as T;
}

async function request(url: string, init?: RequestInit): Promise<unknown> {
    const response = await fetch(url, {
        headers: { 'Content-Type': 'application/json' },
        ...init
    });

    // 旧接口的兼容层对「没有脚本」返回 200 + success=false；
    // 其余非 2xx 基本是路径写错或服务没起来，直接按 HTTP 报
    if (!response.ok) {
        throw new ScriptApiError(`http.${response.status}`, `HTTP ${response.status} ${url}`);
    }

    const text = await response.text();
    if (!text) {
        return null;
    }
    try {
        return JSON.parse(text);
    } catch {
        throw new ScriptApiError('http.non-json', `响应不是 JSON：${text.slice(0, 200)}`);
    }
}

export const jsonInit = (method: string, body?: unknown): RequestInit => ({
    method,
    body: body === undefined ? undefined : JSON.stringify(body)
});

export { request };
