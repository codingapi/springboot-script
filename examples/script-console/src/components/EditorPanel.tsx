import { useEffect, useMemo, useRef, useState } from 'react';
import type { ScriptFeatures } from '../api/scripts';
import type { ResultMessage } from '../api/types';
import { ResultPanel } from './ResultPanel';

interface Props {
    scriptKey: string | null;
    scriptType: string | null;
    content: string;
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

const PLACEHOLDER = `def execute(String operator) {
    return "hello " + operator
}`;

export function EditorPanel({
    scriptKey,
    scriptType,
    content,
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
    const textareaRef = useRef<HTMLTextAreaElement>(null);
    const gutterRef = useRef<HTMLDivElement>(null);
    const copyTimer = useRef<number | undefined>(undefined);
    const [copied, setCopied] = useState(false);

    useEffect(() => () => window.clearTimeout(copyTimer.current), []);

    // 行号不放进受控 state：它是正文的纯函数，多一个状态只会多一处不同步的机会
    const gutter = useMemo(() => {
        const lines = content.split('\n').length;
        return Array.from({ length: Math.max(lines, 1) }, (_, index) => index + 1).join('\n');
    }, [content]);

    const copyKey = async () => {
        if (!scriptKey) {
            return;
        }
        try {
            await navigator.clipboard.writeText(scriptKey);
            setCopied(true);
            copyTimer.current = window.setTimeout(() => setCopied(false), 1200);
        } catch {
            // 非安全上下文（http + 非 localhost）拿不到剪贴板，key 本来就显示在旁边
            setCopied(false);
        }
    };

    const canSave = features.draft || !!scriptKey;

    return (
        <section className="editor-panel">
            <div className="toolbar">
                <div className="keyline">
                    <span className="label">key</span>
                    <code title={scriptKey ?? ''}>{scriptKey ?? '未选择'}</code>
                    <button type="button" className="mini-btn" disabled={!scriptKey} onClick={copyKey}>
                        {copied ? '已复制' : '复制'}
                    </button>
                    {loading && <span className="chip">加载中…</span>}
                    {scriptType && <span className="chip">{scriptType}</span>}
                </div>

                <div className="actions">
                    <button type="button" className="btn" disabled={busy} onClick={onCompile}>
                        校验
                    </button>
                    <button
                        type="button"
                        className="btn primary"
                        disabled={!canSave || busy}
                        onClick={onSave}
                    >
                        保存
                    </button>
                    <button
                        type="button"
                        className="btn"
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
                        className="btn"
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
                        className="btn ghost"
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
            </div>

            <div className="code-wrap">
                <div className="gutter" ref={gutterRef} aria-hidden="true">
                    {gutter}
                </div>
                <textarea
                    ref={textareaRef}
                    className="code-editor"
                    spellCheck={false}
                    autoComplete="off"
                    placeholder={PLACEHOLDER}
                    value={content}
                    onChange={(event) => onChange(event.target.value)}
                    onScroll={() => {
                        const textarea = textareaRef.current;
                        const lineNumbers = gutterRef.current;
                        if (textarea && lineNumbers) {
                            lineNumbers.style.transform = `translateY(${-textarea.scrollTop}px)`;
                        }
                    }}
                />
            </div>

            <ResultPanel result={result} />
        </section>
    );
}
