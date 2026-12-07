import { Suspense, lazy } from 'react';
import { NewOrderDialog } from './components/NewOrderDialog';
import { OrderPanel } from './components/OrderPanel';
import { RunPanel } from './components/RunPanel';
import { TopBar } from './components/TopBar';
import { TypePanel } from './components/TypePanel';
import { useScriptConsole } from './hooks/useScriptConsole';

/**
 * 编辑器单独拆包：CodeMirror 是这里唯一的重量级依赖，异步取它，
 * 左侧列表和顶部工具栏就不用等编辑器下载完才出来。
 */
const EditorPanel = lazy(() =>
    import('./components/EditorPanel').then((module) => ({ default: module.EditorPanel }))
);

/**
 * 一套界面 + 两个接口适配器。
 *
 * 组件不知道 /api/script 与 /api/groovy-script 的差别，能力差异全部来自
 * `features`：旧接口没有草稿/发布/试运行，按钮就置灰并说明原因。
 * 把差异抹平成「都能点、点了报错」是对使用者的误导。
 */
export default function App() {
    const ui = useScriptConsole();

    return (
        <>
            <div className="app">
                <TopBar mode={ui.mode} conn={ui.conn} onSwitch={ui.switchMode} />

                <main className="layout">
                    <aside className="sidebar">
                        <OrderPanel
                            orders={ui.orders}
                            activeId={ui.selection.order?.id ?? null}
                            onSelect={ui.selectOrder}
                            onRun={ui.runOrder}
                            onNew={() => ui.setDialogOpen(true)}
                        />
                        <TypePanel
                            types={ui.types}
                            listTypes={ui.features.listTypes}
                            activeType={ui.selection.order ? null : ui.selection.type}
                            onPick={ui.startNew}
                        />
                    </aside>

                    <Suspense fallback={<section className="editor-panel" />}>
                        <EditorPanel
                            scriptKey={ui.selection.key}
                            scriptType={ui.selection.type}
                            content={ui.content}
                            schema={ui.schema}
                            loading={ui.editorLoading}
                            busy={ui.busy}
                            features={ui.features}
                            result={ui.result}
                            onChange={ui.setContent}
                            onCompile={ui.compile}
                            onSave={ui.save}
                            onDraft={ui.saveDraft}
                            onPublish={ui.publish}
                            onRun={ui.execute}
                        />
                    </Suspense>

                    <aside className="meta-panel">
                        <RunPanel
                            enabled={ui.features.execute}
                            schema={ui.schema}
                            args={ui.args}
                            onArgsChange={ui.setArgs}
                            bindsText={ui.bindsText}
                            onBindsChange={ui.setBindsText}
                        />
                    </aside>
                </main>
            </div>

            {ui.dialogOpen && (
                <NewOrderDialog
                    busy={ui.busy}
                    onClose={() => ui.setDialogOpen(false)}
                    onCreate={ui.createOrder}
                />
            )}
        </>
    );
}
