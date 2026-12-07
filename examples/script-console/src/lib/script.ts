import type { FieldMeta, ScriptSchema, ScriptTypeMeta } from '../api/types';

/** 按元数据拼一个可运行的骨架，省得新建时面对空白 */
export function defaultScript(type: ScriptTypeMeta): string {
    const params = (type.requests ?? []).map((request) => `${request.dataType || 'String'} ${request.name}`);
    return `def ${type.method || 'execute'}(${params.join(', ')}) {\n    return "hello"\n}\n`;
}

/**
 * 按 binds 的声明类型拼一份占位对象。
 *
 * 不做这件事的话，用户得自己从空白 JSON 开始猜字段名 —— 而字段名正是
 * schema 已经告诉我们的信息。
 */
export function suggestBinds(schema: ScriptSchema | null): Record<string, unknown> {
    const result: Record<string, unknown> = {};
    if (!schema) {
        return result;
    }
    const types = schema.types ?? {};

    (schema.binds ?? []).forEach((bind) => {
        const definition = bind.dataType ? types[bind.dataType] : undefined;
        if (!definition?.fields?.length) {
            result[bind.name] = {};
            return;
        }
        const value: Record<string, unknown> = {};
        definition.fields.forEach((field) => {
            const placeholder = placeholderOf(field);
            if (placeholder !== undefined) {
                value[field.name] = placeholder;
            }
        });
        result[bind.name] = value;
    });
    return result;
}

export function isStringType(dataType?: string | null): boolean {
    const type = (dataType ?? '').toLowerCase();
    return type === 'string' || type === 'charsequence' || type === 'char';
}

function placeholderOf(field: FieldMeta): unknown {
    const type = (field.dataType ?? '').toLowerCase();
    if (isStringType(type)) {
        return field.name;
    }
    if (isNumeric(type)) {
        return 1;
    }
    if (type === 'boolean') {
        return true;
    }
    return undefined;
}

function isNumeric(type: string): boolean {
    return ['int', 'integer', 'long', 'short', 'byte', 'double', 'float', 'biginteger', 'bigdecimal'].includes(type);
}

/**
 * 表单里的字符串按声明类型转成 JSON 值。
 * 后端按元数据反序列化，这里传错类型会在反射调用时才报错，所以先转对。
 */
export function coerce(value: string, dataType?: string | null): unknown {
    const type = (dataType ?? '').toLowerCase();
    if (type === 'string' || type === 'charsequence' || type === 'char') {
        return value;
    }
    if (isNumeric(type)) {
        return Number(value);
    }
    if (type === 'boolean') {
        return value === 'true';
    }
    try {
        return JSON.parse(value);
    } catch {
        return value;
    }
}

/** 「可用字段」的展示文本：类型 -> 字段: 类型 */
export function typeTreeText(schema: ScriptSchema | null): string {
    if (!schema?.types) {
        return '';
    }
    const lines: string[] = [];
    Object.entries(schema.types).forEach(([typeName, type]) => {
        lines.push(typeName);
        (type.fields ?? []).forEach((field) => {
            lines.push(`  ${field.name}: ${field.dataType || 'Object'}`);
        });
    });
    return lines.join('\n');
}
