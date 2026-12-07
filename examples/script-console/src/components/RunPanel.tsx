import type { ScriptSchema } from '../api/types';
import { PanelHeader } from './PanelHeader';

interface Props {
    enabled: boolean;
    schema: ScriptSchema | null;
    args: string[];
    onArgsChange: (args: string[]) => void;
    bindsText: string;
    onBindsChange: (text: string) => void;
}

/**
 * 试运行表单：形参与 binds 都按元数据生成。
 *
 * 状态在 useScriptConsole 里，不在本组件内 —— 触发按钮在编辑器工具栏，
 * 表单在右侧面板，两边必须是同一份数据。
 */
export function RunPanel({ enabled, schema, args, onArgsChange, bindsText, onBindsChange }: Props) {
    const requests = schema?.requests ?? [];

    return (
        <section className="panel">
            <PanelHeader title="试运行" />

            <div className="run-form">
                {!enabled && (
                    <p className="hint">旧接口没有 execute，试运行请用订单列表里的「执行」。</p>
                )}

                {enabled &&
                    requests.map((request, index) => (
                        <div className="field" key={request.name}>
                            <label>
                                参数 <code>{request.name}</code> · {request.dataType || ''}
                            </label>
                            <input
                                type="text"
                                value={args[index] ?? ''}
                                placeholder={request.dataType || 'String'}
                                onChange={(event) =>
                                    onArgsChange(
                                        args.map((value, position) =>
                                            position === index ? event.target.value : value
                                        )
                                    )
                                }
                            />
                        </div>
                    ))}

                {enabled && (
                    <>
                        <div className="field">
                            <label>
                                绑定对象 <code>binds</code> · JSON
                            </label>
                            <textarea
                                spellCheck={false}
                                value={bindsText}
                                onChange={(event) => onBindsChange(event.target.value)}
                            />
                        </div>
                        <p className="hint">binds 会按元数据声明的类型反序列化后注入脚本。</p>
                    </>
                )}
            </div>
        </section>
    );
}
