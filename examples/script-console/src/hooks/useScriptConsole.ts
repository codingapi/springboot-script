import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ScriptApiError } from '../api/client';
import { demoApi } from '../api/demo';
import { scriptApi, type ScriptApi } from '../api/scripts';
import type {
    CreateOrderRequest,
    Mode,
    OrderVO,
    ResultMessage,
    ScriptSchema,
    ScriptTypeMeta
} from '../api/types';
import { defaultScript, coerce, isStringType, suggestBinds } from '../lib/script';

/** 当前编辑的对象：可能是业务对象（有 key），也可能是刚从类型新建（还没 key） */
export interface Selection {
    order: OrderVO | null;
    key: string | null;
    type: string | null;
}

export interface Connection {
    ok: boolean;
    text: string;
}

function readModeFromUrl(): Mode {
    const params = new URLSearchParams(window.location.search);
    return params.get('mode') === 'legacy' ? 'legacy' : 'modern';
}

function describe(api: ScriptApi): string {
    return api.features.draft
        ? `${api.endpoint}：支持类型列表、草稿、发布、试运行。`
        : `${api.endpoint}：只支持编译校验与「按 key 读写」，没有类型列表、草稿、发布、试运行。`;
}

/**
 * 维护台的状态机。
 *
 * 之所以集中在一个 hook 里而不是散在组件内：切换接口模式时要同时做四件事
 * （换适配器、刷新两个列表、保留并重载当前脚本、更新地址栏），
 * 散在组件里很容易漏掉其中一步，而漏掉的表现是「界面看着正常但数据不对」。
 */
export function useScriptConsole() {
    const [mode, setMode] = useState<Mode>(readModeFromUrl);
    const [api, setApi] = useState<ScriptApi>(() => scriptApi(readModeFromUrl()));
    const [orders, setOrders] = useState<OrderVO[]>([]);
    const [types, setTypes] = useState<ScriptTypeMeta[]>([]);
    const [selection, setSelection] = useState<Selection>({ order: null, key: null, type: null });
    const [content, setContent] = useState('');
    const [schema, setSchema] = useState<ScriptSchema | null>(null);
    const [conn, setConn] = useState<Connection>({ ok: false, text: '连接中' });
    const [result, setResult] = useState<ResultMessage | null>(null);
    const [busy, setBusy] = useState(false);
    const [editorLoading, setEditorLoading] = useState(false);
    const [dialogOpen, setDialogOpen] = useState(false);

    // 试运行表单放这里而不是 RunPanel 内部：触发按钮在编辑器工具栏，
    // 表单在右侧面板 —— 两边必须是同一份状态，否则「改完参数忘了保存」就会用旧值。
    const [args, setArgs] = useState<string[]>([]);
    const [bindsText, setBindsText] = useState('{}');

    const selectionRef = useRef(selection);
    /** 编辑器加载的序号：快速连点两个订单时，只认最后一次的结果 */
    const loadSeq = useRef(0);
    const booted = useRef(false);

    const applySelection = useCallback((next: Selection) => {
        selectionRef.current = next;
        setSelection(next);
    }, []);

    const showError = useCallback((error: unknown) => {
        if (error instanceof ScriptApiError) {
            setResult({ kind: 'err', title: '失败', code: error.code, body: error.message });
            return;
        }
        setResult({
            kind: 'err',
            title: '失败',
            body: error instanceof Error ? error.message : String(error)
        });
    }, []);

    const loadSelection = useCallback(
        async (target: ScriptApi, next: Selection, fallbackContent = '') => {
            const token = ++loadSeq.current;
            applySelection(next);
            setEditorLoading(true);
            try {
                let body = fallbackContent;
                if (next.key) {
                    const script = await target.load(next.key);
                    if (token !== loadSeq.current) {
                        return;
                    }
                    body = script.content;
                }
                setContent(body);

                const nextSchema = await target.schema(next.type, next.key);
                if (token !== loadSeq.current) {
                    return;
                }
                setSchema(nextSchema);
            } catch (error) {
                if (token === loadSeq.current) {
                    showError(error);
                }
            } finally {
                if (token === loadSeq.current) {
                    setEditorLoading(false);
                }
            }
        },
        [applySelection, showError]
    );

    const refreshOrders = useCallback(
        async () => {
            try {
                const list = (await demoApi.listOrders()) ?? [];
                setOrders(list);
                setConn({ ok: true, text: `已连接 · ${list.length} 个业务对象` });
                return list;
            } catch (error) {
                setOrders([]);
                setConn({ ok: false, text: '连接失败' });
                showError(error);
                return null;
            }
        },
        [showError]
    );

    const refreshTypes = useCallback(
        async (target: ScriptApi) => {
            if (!target.features.listTypes) {
                setTypes([]);
                return;
            }
            try {
                setTypes(await target.listTypes());
            } catch (error) {
                setTypes([]);
                showError(error);
            }
        },
        [showError]
    );

    // ---------------- 动作 ----------------

    const selectOrder = useCallback(
        async (order: OrderVO) => {
            // 有 key（KEY / REF）就按 key 回查脚本表；没有 key（CONTENT）时正文就在业务对象上，
            // 直接喂给编辑器，不再多查一次
            await loadSelection(
                api,
                {
                    order,
                    key: order.scriptKey ?? null,
                    type: order.scriptType ?? null
                },
                order.scriptKey ? '' : order.content ?? ''
            );
        },
        [api, loadSelection]
    );

    const startNew = useCallback(
        async (type: ScriptTypeMeta) => {
            await loadSelection(api, { order: null, key: null, type: type.type }, defaultScript(type));
        },
        [api, loadSelection]
    );

    const switchMode = useCallback(
        async (next: Mode) => {
            if (next === mode) {
                return;
            }
            const target = scriptApi(next);
            setMode(next);
            setApi(target);
            try {
                window.history.replaceState(null, '', `?mode=${next}`);
            } catch {
                // 内嵌预览里可能不允许改地址栏，不影响功能
            }

            await Promise.all([refreshOrders(), refreshTypes(target)]);

            // 切换接口模式时保留当前 key 并重新加载：两个接口读的是同一批脚本，
            // 这正是兼容层存在的意义，不该因为换了个入口就把内容清掉。
            const current = selectionRef.current;
            if (current.key || current.type) {
                await loadSelection(target, current);
            }

            setResult({ kind: 'info', title: target.name, body: describe(target) });
        },
        [loadSelection, mode, refreshOrders, refreshTypes]
    );

    const compile = useCallback(async () => {
        if (!content.trim()) {
            setResult({ kind: 'err', title: '无法校验', body: '脚本正文为空' });
            return;
        }
        setBusy(true);
        try {
            await api.compile(content);
            setResult({ kind: 'ok', title: '编译通过', body: '语法校验未落库。' });
        } catch (error) {
            showError(error);
        } finally {
            setBusy(false);
        }
    }, [api, content, showError]);

    const save = useCallback(async () => {
        if (!content.trim()) {
            setResult({ kind: 'err', title: '无法保存', body: '脚本正文为空' });
            return;
        }
        if (api.id === 'legacy' && !selection.key) {
            setResult({
                kind: 'err',
                title: '旧接口不能新建脚本',
                body: '旧接口 /save 只改已存在的脚本（key 必填）。新建请走业务对象创建，或切到新接口。'
            });
            return;
        }
        setBusy(true);
        try {
            const saved = await api.save({
                key: selection.key,
                type: selection.type,
                content
            });
            applySelection({ ...selectionRef.current, key: saved.key });
            setResult({ kind: 'ok', title: '已保存', body: `key：${saved.key}\n正文已覆盖，key 不变。` });
        } catch (error) {
            showError(error);
        } finally {
            setBusy(false);
        }
    }, [api, applySelection, content, selection.key, selection.type, showError]);

    const saveDraft = useCallback(async () => {
        if (!content.trim()) {
            setResult({ kind: 'err', title: '无法保存', body: '脚本正文为空' });
            return;
        }
        setBusy(true);
        try {
            const saved = await api.saveDraft({
                key: selection.key,
                type: selection.type,
                content
            });
            applySelection({ ...selectionRef.current, key: saved.key });
            setResult({
                kind: 'ok',
                title: '草稿已保存',
                body: `key：${saved.key}\n业务对象引用这个 key 时自动晋升为正式脚本。`
            });
        } catch (error) {
            showError(error);
        } finally {
            setBusy(false);
        }
    }, [api, applySelection, content, selection.key, selection.type, showError]);

    const publish = useCallback(async () => {
        if (!selection.key) {
            return;
        }
        setBusy(true);
        try {
            const data = await api.publish(selection.key);
            setResult({
                kind: data?.promoted ? 'ok' : 'info',
                title: data?.promoted ? '已发布' : '无需发布',
                body:
                    `key：${selection.key}` +
                    (data?.promoted ? '\n草稿已晋升为正式脚本。' : '\n它已经是正式脚本。')
            });
        } catch (error) {
            showError(error);
        } finally {
            setBusy(false);
        }
    }, [api, selection.key, showError]);

    const execute = useCallback(async () => {
        if (!schema || !selection.type) {
            setResult({
                kind: 'err',
                title: '无法试运行',
                body: '缺少元数据：先在字段上声明 @GroovyScript(type)，或用类型列表新建。'
            });
            return;
        }

        let binds: Record<string, unknown>;
        try {
            binds = bindsText.trim() ? (JSON.parse(bindsText) as Record<string, unknown>) : {};
        } catch (error) {
            setResult({
                kind: 'err',
                title: 'binds 不是合法 JSON',
                body: error instanceof Error ? error.message : String(error)
            });
            return;
        }

        const requests = schema.requests ?? [];
        const values = args.map((value, index) => coerce(value, requests[index]?.dataType));

        setBusy(true);
        try {
            const value = await api.execute({
                type: selection.type,
                content,
                binds,
                args: values
            });
            setResult({ kind: 'ok', title: '试运行结果', body: value === null ? 'null' : String(value) });
        } catch (error) {
            showError(error);
        } finally {
            setBusy(false);
        }
    }, [api, args, bindsText, content, schema, selection.type, showError]);

    const runOrder = useCallback(
        async (order: OrderVO) => {
            try {
                const data = await demoApi.runOrder(order.id, 'console');
                if (data && data.success === false) {
                    setResult({ kind: 'err', title: '执行失败', body: data.message });
                    return;
                }
                setResult({
                    kind: 'ok',
                    title: `订单 #${order.id} 执行结果`,
                    body: data?.result ?? 'null'
                });
            } catch (error) {
                showError(error);
            }
        },
        [showError]
    );

    const createOrder = useCallback(
        async (form: CreateOrderRequest) => {
            setBusy(true);
            try {
                const created = await demoApi.createOrder(form);
                setDialogOpen(false);
                await refreshOrders();
                await selectOrder(created);
                setResult({
                    kind: 'ok',
                    title: '订单已创建',
                    body:
                        `#${created.id} ${created.name}` +
                        (created.scriptKey ? `\n脚本 key：${created.scriptKey}` : '')
                });
                return true;
            } catch (error) {
                showError(error);
                return false;
            } finally {
                setBusy(false);
            }
        },
        [api, refreshOrders, selectOrder, showError]
    );

    // ---------------- 启动 ----------------

    // schema 换了就把试运行表单重置成新类型的形状：
    // 形参个数、绑定对象都可能不同，留着旧值会发出一个注定失败的请求。
    useEffect(() => {
        const requests = schema?.requests ?? [];
        setArgs(requests.map((request) => (isStringType(request.dataType) ? 'console' : '')));
        setBindsText(JSON.stringify(suggestBinds(schema), null, 2));
    }, [schema]);

    useEffect(() => {
        if (booted.current) {
            return;
        }
        booted.current = true;
        const target = scriptApi(readModeFromUrl());
        void Promise.all([refreshOrders(), refreshTypes(target)]).then(() => {
            setResult({ kind: 'info', title: target.name, body: describe(target) });
        });
    }, [refreshOrders, refreshTypes]);

    const features = useMemo(() => api.features, [api]);

    return {
        mode,
        api,
        features,
        orders,
        types,
        selection,
        content,
        schema,
        conn,
        result,
        busy,
        editorLoading,
        dialogOpen,
        setContent,
        setDialogOpen,
        args,
        setArgs,
        bindsText,
        setBindsText,
        selectOrder,
        startNew,
        switchMode,
        compile,
        save,
        saveDraft,
        publish,
        execute,
        runOrder,
        createOrder
    };
}

export type ScriptConsole = ReturnType<typeof useScriptConsole>;
