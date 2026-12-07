import type { ScriptMetadata, ScriptTypeInfo } from '@coding-script/script-engine';
import type { ScriptSchema } from '../api/types';

/**
 * 后端 schema → 编辑器组件的 `ScriptMetadata`。
 *
 * 两边字段几乎同名，差异只有两处，全部在这里吸收，组件侧不需要知道后端长什么样：
 *
 * 1. 组件要求 `dataType` 必填，而后端字段的类型来自反射，注解没写就是 null；
 * 2. 组件要求 `types[*].fields` / `functions` 必填，后端空类型的这两个集合可能被省掉。
 *
 * 另外还有一件必须做的事：组件的链式补全（`order.` 之后）靠 `types` 里的条目逐段查，
 * 查不到就断。后端只登记自定义类型，基础类型（String/Integer…）不在里面，
 * 补到 `order.name.` 这种就停了。所以要按「实际被引用到的类型」补空条目 ——
 * 只补引用到的，不能把常见类型全都铺进去：属性面板会把 `types` 原样列出来，
 * 铺全会变成一长串跟当前脚本无关的类型。
 */
export function toScriptMetadata(schema: ScriptSchema | null): ScriptMetadata | undefined {
    if (!schema) {
        return undefined;
    }

    const types: Record<string, ScriptTypeInfo> = {};
    const referenced = new Set<string>();

    const note = (dataType?: string | null) => {
        if (dataType && !types[dataType] && !schema.types?.[dataType]) {
            referenced.add(dataType);
        }
    };

    Object.entries(schema.types ?? {}).forEach(([name, type]) => {
        const fields = (type.fields ?? []).map((field) => {
            note(field.dataType);
            return {
                name: field.name,
                dataType: field.dataType || 'Object',
                description: field.description ?? undefined
            };
        });
        const functions = (type.functions ?? []).map((fn) => {
            note(fn.returnType);
            return {
                name: fn.name,
                description: fn.description ?? undefined,
                returnType: fn.returnType ?? undefined,
                parameters: (fn.parameters ?? []).map((parameter) => {
                    note(parameter.dataType);
                    return {
                        name: parameter.name,
                        dataType: parameter.dataType || 'Object',
                        description: parameter.description ?? undefined
                    };
                })
            };
        });

        types[name] = {
            dataType: type.dataType || name,
            description: type.description ?? undefined,
            fields,
            functions
        };
    });

    const binds = (schema.binds ?? []).map((bind) => {
        note(bind.dataType);
        return {
            name: bind.name,
            dataType: bind.dataType || 'Object',
            description: bind.description ?? undefined
        };
    });
    const requests = (schema.requests ?? []).map((request) => {
        note(request.dataType);
        return {
            name: request.name,
            dataType: request.dataType || 'Object',
            description: request.description ?? undefined
        };
    });
    note(schema.returnType);

    // 引用到但后端没登记的类型补个空条目：补全查到这一层就停，
    // 面板上也只多一个空类型，不会像铺全量那样冒出一堆无关项。
    referenced.forEach((dataType) => {
        types[dataType] = { dataType, fields: [], functions: [] };
    });

    return {
        mainMethod: schema.mainMethod ?? undefined,
        returnType: schema.returnType ?? undefined,
        description: describe(schema.description),
        binds,
        requests,
        types
    };
}

/**
 * 组件的「脚本说明」弹框按 HTML 渲染（`dangerouslySetInnerHTML`）。
 * 后端的 description 是注解里的纯文本，直接透传的话，描述里一个 `<`
 * 就会把后面的内容吞掉，所以先转义。换行不用处理，组件自己会转 `<br>`。
 */
function describe(text?: string | null): string | undefined {
    if (!text) {
        return undefined;
    }
    return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}
