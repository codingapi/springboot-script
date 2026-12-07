import { useEffect, useMemo, useRef, useState } from 'react';
import { ScriptCodeEditor } from '@coding-script/script-engine';
import type { ScriptFeatures } from '../api/scripts';
import type { ResultMessage, ScriptSchema } from '../api/types';
import { toScriptMetadata } from '../lib/metadata';
import { ResultPanel } from './ResultPanel';

interface Props {
    scriptKey: string | null;
    scriptType: string | null;
    content: string;
    schema: ScriptSchema | null;
    loading: boolean;
    busy: boolean;
    features: ScriptFeatures;
    result: ResultMessage | null;
    onChange: (value: string) => void;
    onCompile: () => void;
    onSave: () => void;
    onDraft: () => void;
    onPublish: () => void;
    onRun: () => void;
}

/**
 * 编辑区。
 *
 * 代码区、属性面板、补全、格式化、全屏全部来自 `@coding-script/script-engine`：
 * 这个库本来就是为这套元数据写的，属性面板的层级树和链式补全（`request.test.name`）
 * 直接吃后端 `GroovyMetadata`，自己再实现一遍只会更差。
 *
 * 这里只做两件事：
 * 1. 把后端 schema 转成组件要求的 `ScriptMetadata`（见 lib/metadata.ts）；
 * 2. 用 `toolbarExtra` 挂上保存/草稿/发布/试运行 —— 组件工具栏按钮没有 disabled，
 *    而这几件事恰好都有「当前接口不支持」的状态，用原生按钮才能如实置灰。
 */
export function EditorPanel({
    scriptKey,
    scriptType,
    content,
    schema,
    loading,
    busy,
    features,
    result,
    onChange,
    onCompile,
    onSave,
    onDraft,
    onPublish,
    onRun
}: Props) {
    const [theme, setTheme] = useState<'dark' | 'light'>('dark');
    const [copied, setCopied] = useState(false);
    const copyTimer = useRef<number | undefined>(undefined);
    const metadata = useMemo(() => toScriptMetadata(schema), [schema]);

    useEffect(() => () => window.clearTimeout(copyTimer.current), []);

    const copyKey = async () => {
        if (!scriptKey) {
            return;
        }
        try {
            await navigator.clipboard.writeText(scriptKey);
            setCopied(true);
            copyTimer.current = window.setTimeout(() => setCopied(false), 1200);
        } catch {
            // 非安全上下文（http + 非 localhost）拿不到剪贴板，key 本来就显示在标题上
            setCopied(false);
        }
    };

    const canSave = features.draft || !!scriptKey;

    /*
       属性面板的展开状态是组件内部的 useState，只在挂载那一刻取一次
       （`defaultSidebarOpen ?? metadata != null`）。schema 是异步来的，
       挂载时 metadata 还是空的，面板就会一直关着，只能手动点开。
       所以把「有没有 metadata」编进 key：schema 到位的瞬间重挂一次，
       面板就按默认值展开了。重挂不丢内容 —— value 是受控的。
    */
    const editorKey = `${scriptKey ?? 'blank'}:${metadata ? 'ready' : 'idle'}`;

    return (
        <section className="editor-panel">
            <ScriptCodeEditor
                key={editorKey}
                value={content}
                onChange={onChange}
                language="groovy"
                title={scriptKey ?? '未选择脚本'}
                placeholder={'def execute(String operator) {\n    return "hello " + operator\n}'}
                metadata={metadata}
                defaultTheme="dark"
                onThemeChange={setTheme}
                enableThemeToggle
                enableFormat
                enableCompile
                enableFullscreen
                onCompile={() => onCompile()}
                options={{ fontSize: 13, minHeight: 360, maxHeight: 1200 }}
                toolbarExtra={
                    <div className={`ed-actions ${theme}`}>
                        {scriptType && <span className="ed-chip">{scriptType}</span>}
                        {loading && <span className="ed-chip">加载中…</span>}

                        <button
                            type="button"
                            className="ed-btn"
                            disabled={!scriptKey}
                            onClick={copyKey}
                        >
                            {copied ? '已复制' : '复制 key'}
                        </button>

                        <button
                            type="button"
                            className="ed-btn primary"
                            disabled={!canSave || busy}
                            onClick={onSave}
                        >
                            保存
                        </button>

                        <button
                            type="button"
                            className="ed-btn"
                            disabled={!features.draft || busy}
                            title={
                                features.draft
                                    ? '保存为草稿，业务对象引用时自动晋升'
                                    : '旧接口没有草稿：/save 只改已存在的脚本'
                            }
                            onClick={onDraft}
                        >
                            存草稿
                        </button>

                        <button
                            type="button"
                            className="ed-btn"
                            disabled={!features.publish || !scriptKey || busy}
                            title={
                                features.publish
                                    ? '立即发布当前 key 的草稿'
                                    : '旧接口没有发布：保存不改变脚本状态'
                            }
                            onClick={onPublish}
                        >
                            发布
                        </button>

                        <button
                            type="button"
                            className="ed-btn"
                            disabled={!features.execute || busy}
                            title={
                                features.execute
                                    ? '按元数据声明试运行编辑器里的正文'
                                    : '旧接口没有 execute，请用订单列表里的「执行」'
                            }
                            onClick={onRun}
                        >
                            试运行
                        </button>
                    </div>
                }
            />

            <ResultPanel result={result} />
        </section>
    );
}
