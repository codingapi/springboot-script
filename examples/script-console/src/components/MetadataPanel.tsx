import { useMemo } from 'react';
import type { FieldMeta, ScriptSchema } from '../api/types';
import { typeTreeText } from '../lib/script';
import { PanelHeader } from './PanelHeader';

interface Props {
    schema: ScriptSchema | null;
    hasKey: boolean;
}

export function MetadataPanel({ schema, hasKey }: Props) {
    const typeTree = useMemo(() => typeTreeText(schema), [schema]);

    return (
        <section className="panel">
            <PanelHeader title="元数据" extra={schema?.mainMethod ?? ''} />

            <div className="meta-body">
                {!schema ? (
                    <p className="hint">
                        {hasKey
                            ? '这个 key 没有编辑器 schema：脚本行上的 meta_type 为空（字段没写 @GroovyScript(type)），或声明类没被扫描到。'
                            : '选择一个脚本后显示类型结构'}
                    </p>
                ) : (
                    <>
                        <div className="meta-row">
                            <span className="k">方法</span>
                            <span className="v">{schema.mainMethod || '-'}</span>
                        </div>
                        <div className="meta-row">
                            <span className="k">返回</span>
                            <span className="v">{schema.returnType || 'Object'}</span>
                        </div>
                        {schema.description && <p className="hint meta-desc">{schema.description}</p>}

                        <MetaList title="绑定（脚本里可直接访问）" list={schema.binds} />
                        <MetaList title="参数（顺序即形参顺序）" list={schema.requests} />

                        <div className="meta-section">
                            <h3>可用字段</h3>
                            {typeTree ? (
                                <pre className="type-tree">{typeTree}</pre>
                            ) : (
                                <p className="hint">无</p>
                            )}
                        </div>
                    </>
                )}
            </div>
        </section>
    );
}

function MetaList({ title, list }: { title: string; list?: FieldMeta[] }) {
    return (
        <div className="meta-section">
            <h3>{title}</h3>
            {list && list.length > 0 ? (
                <ul className="meta-list">
                    {list.map((field) => (
                        <li key={field.name}>
                            {field.name}
                            <span className="t">{field.dataType || ''}</span>
                        </li>
                    ))}
                </ul>
            ) : (
                <p className="hint">无</p>
            )}
        </div>
    );
}
