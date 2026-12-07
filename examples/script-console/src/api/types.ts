/**
 * 后端契约的类型定义。
 *
 * 脚本接口的信封来自 com.codingapi.springboot.framework.dto.response，
 * 失败也是 HTTP 200 + success=false，所以客户端只需要认 `success` 一个字段。
 */

export type Mode = 'modern' | 'legacy';

/** 框架统一响应信封；`legacy` 的 getScript 直接返回字符串时没有信封 */
export interface Envelope<T> {
    success?: boolean;
    errCode?: string | null;
    errMessage?: string | null;
    data?: T;
}

/** 元数据里的一个字段（绑定对象字段 / 形参） */
export interface FieldMeta {
    name: string;
    dataType?: string | null;
    description?: string | null;
}

/** GET /api/script/metadata 的列表项 */
export interface ScriptTypeMeta {
    type: string;
    description?: string | null;
    method?: string | null;
    returnType?: string | null;
    binds?: FieldMeta[];
    requests?: FieldMeta[];
    tag?: string | null;
    remark?: string | null;
}

/**
 * 元数据里一个可调用的函数（对应后端 GroovyFunction）。
 *
 * 结构正好是编辑器组件 `ScriptFunctionInfo` 的形状，转换时原样带过去。
 */
export interface FunctionMeta {
    name: string;
    description?: string | null;
    returnType?: string | null;
    parameters?: FieldMeta[];
}

/** 编辑器 schema 里的一个类型，对应后端 GroovyType */
export interface GroovyTypeMeta {
    description?: string | null;
    dataType?: string | null;
    fields?: FieldMeta[];
    functions?: FunctionMeta[];
    /** 后端 GroovyType.isEmpty() 被 Jackson 当属性序列化出来了 */
    empty?: boolean;
}

export interface ScriptSchema {
    mainMethod?: string | null;
    returnType?: string | null;
    description?: string | null;
    binds?: FieldMeta[];
    requests?: FieldMeta[];
    types?: Record<string, GroovyTypeMeta>;
}

export interface ScriptVO {
    key: string;
    content: string;
}

export interface SaveScriptRequest {
    key?: string | null;
    type?: string | null;
    content: string;
}

export interface ExecuteRequest {
    type: string | null;
    content: string;
    binds: Record<string, unknown>;
    args: unknown[];
}

export interface PublishResult {
    key: string;
    promoted: boolean;
}

/**
 * 业务对象视图（三个示例同形）。
 *
 * legacy 只给 scriptKey（正文在脚本表里），modern 额外带 content；
 * CONTENT 模式只给 content —— 业务侧本来就拿不到 key。
 * 界面因此统一处理：有 key 就按 key 回查，没 key 就用对象上的正文。
 */
export interface OrderVO {
    id: number;
    name: string;
    quantity: number;
    scriptKey?: string | null;
    scriptType?: string | null;
    content?: string | null;
}

export interface CreateOrderRequest {
    name: string;
    quantity: number;
    script?: string;
}

/** 业务接口不走框架信封，失败时返回 {success:false, message} */
export interface RunOrderResult {
    success: boolean;
    result?: string;
    message?: string;
}

/** 结果面板要展示的一条消息 */
export interface ResultMessage {
    kind: 'ok' | 'err' | 'info';
    title: string;
    body?: string;
    code?: string | null;
}
