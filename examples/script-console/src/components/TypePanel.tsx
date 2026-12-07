import type { ScriptTypeMeta } from '../api/types';
import { PanelHeader } from './PanelHeader';

interface Props {
    types: ScriptTypeMeta[];
    listTypes: boolean;
    activeType: string | null;
    onPick: (type: ScriptTypeMeta) => void;
}

export function TypePanel({ types, listTypes, activeType, onPick }: Props) {
    let hint: string;
    if (!listTypes) {
        hint = '旧接口没有类型列表：它按 key 反查元数据，所以入口只能是业务对象。';
    } else if (types.length === 0) {
        hint = '没有注册到 ScriptMetadataProvider';
    } else {
        hint = '点类型可新建一个还没挂到业务对象的脚本';
    }

    return (
        <section className="panel">
            <PanelHeader title="脚本类型" extra={listTypes ? types.length : '-'} />

            <div className="list">
                {types.map((type) => (
                    <button
                        type="button"
                        key={type.type}
                        className={`item${activeType === type.type ? ' active' : ''}`}
                        aria-label={`脚本类型 ${type.type}`}
                        title={type.description ?? ''}
                        onClick={() => onPick(type)}
                    >
                        <div className="name">{type.type}</div>
                        <div className="sub">
                            {type.method || 'execute'} -&gt; {type.returnType || 'Object'}
                        </div>
                    </button>
                ))}
            </div>

            <p className="hint">{hint}</p>
        </section>
    );
}
