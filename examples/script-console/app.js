/**
 * 脚本维护台：一套界面 + 两个接口适配器。
 *
 * 界面本身不认识 /api/script 与 /api/groovy-script 的差别，只调 api.js 里的能力：
 * 旧接口没有类型列表、草稿、发布、试运行，界面就把对应按钮置灰并说明原因
 * —— 这是刻意的，能力的边界应该被看见，而不是被抹平。
 */
(function () {
    'use strict';

    const $ = (id) => document.getElementById(id);

    const el = {
        conn: $('conn'),
        connText: $('connText'),
        modeSwitch: $('modeSwitch'),
        orders: $('orders'),
        orderCount: $('orderCount'),
        types: $('types'),
        typeCount: $('typeCount'),
        typesHint: $('typesHint'),
        keyText: $('keyText'),
        typeChip: $('typeChip'),
        code: $('code'),
        gutter: $('gutter'),
        result: $('result'),
        metaBody: $('metaBody'),
        metaType: $('metaType'),
        runForm: $('runForm'),
        btnCompile: $('btnCompile'),
        btnSave: $('btnSave'),
        btnDraft: $('btnDraft'),
        btnPublish: $('btnPublish'),
        btnRun: $('btnRun'),
        btnCopyKey: $('btnCopyKey'),
        btnNewOrder: $('btnNewOrder'),
        newOrderModal: $('newOrderModal'),
        newOrderName: $('newOrderName'),
        newOrderQuantity: $('newOrderQuantity'),
        newOrderScript: $('newOrderScript'),
        btnCreateOrder: $('btnCreateOrder'),
        btnCancelOrder: $('btnCancelOrder')
    };

    const state = {
        mode: 'modern',
        api: null,
        orders: [],
        types: [],
        order: null,
        key: null,
        type: null,
        schema: null
    };

    // ---------------- 基础渲染 ----------------

    function setConn(ok, text) {
        el.conn.classList.toggle('ok', !!ok);
        el.conn.classList.toggle('err', !ok);
        el.connText.textContent = text;
    }

    function showResult(kind, title, bodyHtml) {
        el.result.innerHTML = '';
        const head = document.createElement('div');
        head.className = 'result-head';
        const badge = document.createElement('span');
        badge.className = 'badge ' + kind;
        badge.textContent = title;
        head.appendChild(badge);
        el.result.appendChild(head);

        if (bodyHtml) {
            const pre = document.createElement('pre');
            pre.innerHTML = bodyHtml;
            el.result.appendChild(pre);
        }
    }

    function escapeHtml(text) {
        return String(text == null ? '' : text)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;');
    }

    function showError(error) {
        const code = error && error.code ? '<span class="err-code">' + escapeHtml(error.code) + '</span> ' : '';
        showResult('err', '失败', code + escapeHtml(error && error.message ? error.message : String(error)));
    }

    function syncGutter() {
        const lines = el.code.value.split('\n').length;
        const numbers = [];
        for (let i = 1; i <= lines; i++) {
            numbers.push(i);
        }
        el.gutter.textContent = numbers.join('\n');
    }

    function clearEditor() {
        el.code.value = '';
        el.keyText.textContent = '未选择';
        el.typeChip.textContent = '';
        el.metaType.textContent = '';
        state.schema = null;
        syncGutter();
        renderMeta();
        renderRunForm();
    }

    function updateButtons() {
        const features = state.api.features;
        // 只有新接口能「从无到有」创建脚本；旧接口 /save 要求 key 已存在
        const canCreate = features.draft;
        el.btnDraft.disabled = !features.draft;
        el.btnPublish.disabled = !features.publish || !state.key;
        el.btnRun.disabled = !features.execute;
        el.btnSave.disabled = !canCreate && !state.key;

        const reasons = {
            draft: '旧接口没有草稿：/save 只改已存在的脚本',
            publish: '旧接口没有发布：保存不改变脚本状态',
            execute: '旧接口没有 execute，请用订单列表里的「执行」'
        };
        el.btnDraft.title = features.draft ? '保存为草稿，业务对象引用时自动晋升' : reasons.draft;
        el.btnPublish.title = features.publish ? '立即发布当前 key 的草稿' : reasons.publish;
        el.btnRun.title = features.execute ? '按元数据声明试运行编辑器里的正文' : reasons.execute;
    }

    // ---------------- 清单 ----------------

    function renderOrders() {
        el.orders.innerHTML = '';
        el.orderCount.textContent = state.orders.length;

        if (!state.orders.length) {
            const p = document.createElement('p');
            p.className = 'hint';
            p.textContent = '没有业务对象，先新建一个';
            el.orders.appendChild(p);
            return;
        }

        state.orders.forEach((order) => {
            const row = document.createElement('div');
            row.className = 'item-row';

            const item = document.createElement('button');
            item.type = 'button';
            item.className = 'item' + (state.order && state.order.id === order.id ? ' active' : '');
            item.setAttribute('aria-label', '订单 ' + order.id);

            const name = document.createElement('div');
            name.className = 'name';
            name.textContent = '#' + order.id + ' ' + (order.name || '未命名');

            const sub = document.createElement('div');
            sub.className = 'sub';
            sub.textContent = order.scriptKey || '（无脚本）';

            item.appendChild(name);
            item.appendChild(sub);
            item.addEventListener('click', () => selectOrder(order));

            const run = document.createElement('button');
            run.type = 'button';
            run.className = 'mini-run';
            run.textContent = '执行';
            run.title = '调用业务接口执行该对象的脚本';
            run.addEventListener('click', async (event) => {
                event.stopPropagation();
                try {
                    const data = await ScriptApi.demo.runOrder(order.id, 'console');
                    if (data && data.success === false) {
                        showResult('err', '执行失败', escapeHtml(data.message));
                        return;
                    }
                    showResult('ok', '订单 #' + order.id + ' 执行结果', escapeHtml(data && data.result));
                } catch (e) {
                    showError(e);
                }
            });

            row.appendChild(item);
            row.appendChild(run);
            el.orders.appendChild(row);
        });
    }

    function renderTypes() {
        el.types.innerHTML = '';
        el.typeCount.textContent = state.types.length;

        if (!state.api.features.listTypes) {
            el.typesHint.textContent = '旧接口没有类型列表：它按 key 反查元数据，所以入口只能是业务对象。';
            return;
        }
        el.typesHint.textContent = state.types.length
            ? '点类型可新建一个还没挂到业务对象的脚本'
            : '没有扫描到 @ScriptType 声明';

        state.types.forEach((type) => {
            const item = document.createElement('button');
            item.type = 'button';
            item.className = 'item' + (state.order == null && state.type === type.type ? ' active' : '');
            item.setAttribute('aria-label', '脚本类型 ' + type.type);

            const name = document.createElement('div');
            name.className = 'name';
            name.textContent = type.type;

            const sub = document.createElement('div');
            sub.className = 'sub';
            sub.textContent = (type.method || 'execute') + ' -> ' + (type.returnType || 'Object');

            item.appendChild(name);
            item.appendChild(sub);
            item.title = type.description || '';
            item.addEventListener('click', () => startNew(type));
            el.types.appendChild(item);
        });
    }

    // ---------------- 元数据 ----------------

    function renderMeta() {
        el.metaBody.innerHTML = '';

        const schema = state.schema;
        if (!schema) {
            const p = document.createElement('p');
            p.className = 'hint';
            p.textContent = state.key
                ? '这个 key 没有编辑器 schema：脚本行上的 meta_type 为空（字段没写 @GroovyScript(type)），或声明类没被扫描到。'
                : '选择一个脚本后显示类型结构';
            el.metaBody.appendChild(p);
            return;
        }

        el.metaType.textContent = schema.mainMethod || '';

        const rows = [
            ['方法', schema.mainMethod || '-'],
            ['返回', schema.returnType || 'Object']
        ];
        rows.forEach(([k, v]) => {
            const row = document.createElement('div');
            row.className = 'meta-row';
            row.innerHTML = '<span class="k">' + k + '</span><span class="v">' + escapeHtml(v) + '</span>';
            el.metaBody.appendChild(row);
        });

        if (schema.description) {
            const p = document.createElement('p');
            p.className = 'hint';
            p.style.padding = '6px 0 0';
            p.textContent = schema.description;
            el.metaBody.appendChild(p);
        }

        el.metaBody.appendChild(buildMetaList('绑定（脚本里可直接访问）', schema.binds));
        el.metaBody.appendChild(buildMetaList('参数（顺序即形参顺序）', schema.requests));
        el.metaBody.appendChild(buildTypeTree(schema.types));
    }

    function buildMetaList(title, list) {
        const section = document.createElement('div');
        section.className = 'meta-section';

        const h = document.createElement('h3');
        h.textContent = title;
        section.appendChild(h);

        if (!list || !list.length) {
            const p = document.createElement('p');
            p.className = 'hint';
            p.style.padding = '0';
            p.textContent = '无';
            section.appendChild(p);
            return section;
        }

        const ul = document.createElement('ul');
        ul.className = 'meta-list';
        list.forEach((field) => {
            const li = document.createElement('li');
            li.innerHTML = escapeHtml(field.name) + '<span class="t">' + escapeHtml(field.dataType || '') + '</span>';
            ul.appendChild(li);
        });
        section.appendChild(ul);
        return section;
    }

    function buildTypeTree(types) {
        const section = document.createElement('div');
        section.className = 'meta-section';

        const h = document.createElement('h3');
        h.textContent = '可用字段';
        section.appendChild(h);

        if (!types || !Object.keys(types).length) {
            const p = document.createElement('p');
            p.className = 'hint';
            p.style.padding = '0';
            p.textContent = '无';
            section.appendChild(p);
            return section;
        }

        const pre = document.createElement('pre');
        pre.className = 'type-tree';
        const lines = [];
        Object.keys(types).forEach((typeName) => {
            const type = types[typeName];
            lines.push(typeName);
            (type.fields || []).forEach((field) => {
                lines.push('  ' + field.name + ': ' + (field.dataType || 'Object'));
            });
        });
        pre.textContent = lines.join('\n');
        section.appendChild(pre);
        return section;
    }

    // ---------------- 试运行 ----------------

    function renderRunForm() {
        el.runForm.innerHTML = '';

        if (!state.api.features.execute) {
            const p = document.createElement('p');
            p.className = 'hint';
            p.textContent = '旧接口没有 execute，试运行请用订单列表里的「执行」。';
            el.runForm.appendChild(p);
            return;
        }

        const requests = (state.schema && state.schema.requests) || [];

        requests.forEach((request, index) => {
            const field = document.createElement('div');
            field.className = 'field';

            const label = document.createElement('label');
            label.innerHTML = '参数 <code>' + escapeHtml(request.name) + '</code> · ' + escapeHtml(request.dataType || '');
            field.appendChild(label);

            const input = document.createElement('input');
            input.type = 'text';
            input.dataset.argIndex = String(index);
            input.dataset.argType = request.dataType || 'String';
            input.value = (request.dataType || '').toLowerCase() === 'string' ? 'console' : '';
            input.placeholder = request.dataType || 'String';
            field.appendChild(input);

            el.runForm.appendChild(field);
        });

        const bindsField = document.createElement('div');
        bindsField.className = 'field';
        const bindsLabel = document.createElement('label');
        bindsLabel.innerHTML = '绑定对象 <code>binds</code> · JSON';
        bindsField.appendChild(bindsLabel);

        const binds = document.createElement('textarea');
        binds.id = 'runBinds';
        binds.spellcheck = false;
        binds.value = JSON.stringify(suggestBinds(), null, 2);
        bindsField.appendChild(binds);
        el.runForm.appendChild(bindsField);

        const note = document.createElement('p');
        note.className = 'hint';
        note.style.padding = '0';
        note.textContent = 'binds 会按元数据声明的类型反序列化后注入脚本。';
        el.runForm.appendChild(note);
    }

    /** 按 binds 的声明类型拼一份占位对象，省得用户从空白开始写 */
    function suggestBinds() {
        const result = {};
        const binds = (state.schema && state.schema.binds) || [];
        const types = (state.schema && state.schema.types) || {};

        binds.forEach((bind) => {
            const def = types[bind.dataType];
            if (!def || !def.fields) {
                result[bind.name] = {};
                return;
            }
            const value = {};
            def.fields.forEach((field) => {
                const type = (field.dataType || '').toLowerCase();
                if (type === 'string') {
                    value[field.name] = field.name;
                } else if (['int', 'integer', 'long', 'short', 'double', 'float', 'biginteger', 'bigdecimal'].includes(type)) {
                    value[field.name] = 1;
                } else if (type === 'boolean') {
                    value[field.name] = true;
                }
            });
            result[bind.name] = value;
        });
        return result;
    }

    function collectArgs() {
        const inputs = Array.from(el.runForm.querySelectorAll('input[data-arg-index]'));
        return inputs
            .sort((a, b) => Number(a.dataset.argIndex) - Number(b.dataset.argIndex))
            .map((input) => coerce(input.value, input.dataset.argType));
    }

    function coerce(value, type) {
        const t = String(type || '').toLowerCase();
        if (t === 'string' || t === 'charsequence' || t === 'char') {
            return value;
        }
        if (['int', 'integer', 'long', 'short', 'byte', 'double', 'float', 'biginteger', 'bigdecimal'].includes(t)) {
            return Number(value);
        }
        if (t === 'boolean') {
            return value === 'true';
        }
        try {
            return JSON.parse(value);
        } catch (e) {
            return value;
        }
    }

    function collectBinds() {
        const textarea = $('runBinds');
        if (!textarea || !textarea.value.trim()) {
            return {};
        }
        return JSON.parse(textarea.value);
    }

    // ---------------- 数据加载 ----------------

    async function refreshOrders() {
        try {
            state.orders = (await ScriptApi.demo.listOrders()) || [];
            renderOrders();
            setConn(true, '已连接 · ' + state.orders.length + ' 个业务对象');
        } catch (e) {
            state.orders = [];
            renderOrders();
            setConn(false, '连接失败');
            showError(e);
        }
    }

    async function refreshTypes() {
        if (!state.api.features.listTypes) {
            state.types = [];
            renderTypes();
            return;
        }
        try {
            state.types = await state.api.listTypes();
        } catch (e) {
            state.types = [];
            showError(e);
        }
        renderTypes();
    }

    async function selectOrder(order) {
        state.order = order;
        state.key = order.scriptKey || null;
        state.type = order.scriptType || null;
        renderOrders();
        renderTypes();
        await loadCurrent();
    }

    async function startNew(type) {
        state.order = null;
        state.key = null;
        state.type = type.type;
        el.code.value = defaultScript(type);
        el.keyText.textContent = '（保存后生成）';
        el.typeChip.textContent = type.type;
        state.schema = await state.api.schema(type.type, null);
        syncGutter();
        renderOrders();
        renderTypes();
        renderMeta();
        renderRunForm();
        updateButtons();
    }

    function defaultScript(type) {
        const requests = (type.requests || []).map((r) => (r.dataType || 'String') + ' ' + r.name);
        return 'def ' + (type.method || 'execute') + '(' + requests.join(', ') + ') {\n    return "hello"\n}\n';
    }

    async function loadCurrent() {
        if (!state.key) {
            clearEditor();
            el.typeChip.textContent = state.type || '';
            state.schema = state.type ? await state.api.schema(state.type, null) : null;
            renderMeta();
            renderRunForm();
            updateButtons();
            return;
        }

        try {
            const script = await state.api.load(state.key);
            el.code.value = script.content || '';
            el.keyText.textContent = state.key;
            el.typeChip.textContent = state.type || '';
            syncGutter();

            state.schema = await state.api.schema(state.type, state.key);
            renderMeta();
            renderRunForm();
            updateButtons();
        } catch (e) {
            showError(e);
        }
    }

    // ---------------- 模式 ----------------

    async function setMode(mode, initial) {
        state.mode = mode;
        state.api = ScriptApi.forMode(mode);

        Array.from(el.modeSwitch.querySelectorAll('button')).forEach((button) => {
            button.classList.toggle('active', button.dataset.mode === mode);
            button.setAttribute('aria-selected', button.dataset.mode === mode ? 'true' : 'false');
        });

        if (!initial) {
            history.replaceState(null, '', '?mode=' + mode);
        }

        if (initial) {
            state.order = null;
            state.key = null;
            state.type = null;
            clearEditor();
        }

        updateButtons();
        await Promise.all([refreshOrders(), refreshTypes()]);

        // 切换模式时保留当前 key 并重新加载：两个接口读的是同一批脚本，
        // 这正是兼容层存在的意义，不该因为换了个入口就把内容清掉
        if (!initial && state.key) {
            renderOrders();
            await loadCurrent();
        }

        showResult('info', state.api.name,
            '当前走 ' + (mode === 'modern' ? '/api/script/*' : '/api/groovy-script/*') +
            (mode === 'modern'
                ? '：支持类型列表、草稿、发布、试运行。'
                : '：只支持编译校验与「按 key 读写」，没有类型列表、草稿、发布、试运行。'));
    }

    // ---------------- 动作 ----------------

    async function doCompile() {
        if (!el.code.value.trim()) {
            return showResult('err', '无法校验', '脚本正文为空');
        }
        try {
            await state.api.compile(el.code.value);
            showResult('ok', '编译通过', '语法校验未落库。');
        } catch (e) {
            showError(e);
        }
    }

    async function doSave() {
        if (!el.code.value.trim()) {
            return showResult('err', '无法保存', '脚本正文为空');
        }
        if (state.mode === 'legacy' && !state.key) {
            return showResult('err', '旧接口不能新建脚本',
                '旧接口 /save 只改已存在的脚本（key 必填）。新建请走业务对象创建，或切到新接口。');
        }
        try {
            const saved = await state.api.save({
                key: state.key,
                type: state.type,
                content: el.code.value
            });
            state.key = saved.key;
            el.keyText.textContent = saved.key;
            updateButtons();
            showResult('ok', '已保存', 'key：' + escapeHtml(saved.key) + '\n正文已覆盖，key 不变。');
        } catch (e) {
            showError(e);
        }
    }

    async function doDraft() {
        try {
            const saved = await state.api.saveDraft({
                key: state.key,
                type: state.type,
                content: el.code.value
            });
            state.key = saved.key;
            el.keyText.textContent = saved.key;
            updateButtons();
            showResult('ok', '草稿已保存',
                'key：' + escapeHtml(saved.key) + '\n业务对象引用这个 key 时自动晋升为正式脚本。');
        } catch (e) {
            showError(e);
        }
    }

    async function doPublish() {
        try {
            const data = await state.api.publish(state.key);
            showResult(data && data.promoted ? 'ok' : 'info',
                data && data.promoted ? '已发布' : '无需发布',
                'key：' + escapeHtml(state.key) +
                (data && data.promoted ? '\n草稿已晋升为正式脚本。' : '\n它已经是正式脚本。'));
        } catch (e) {
            showError(e);
        }
    }

    async function doRun() {
        if (!state.schema || !state.type) {
            return showResult('err', '无法试运行', '缺少元数据：先在字段上声明 @GroovyScript(type)，或用类型列表新建。');
        }
        let binds;
        try {
            binds = collectBinds();
        } catch (e) {
            return showResult('err', 'binds 不是合法 JSON', e.message);
        }
        try {
            const result = await state.api.execute({
                type: state.type,
                content: el.code.value,
                binds,
                args: collectArgs()
            });
            showResult('ok', '试运行结果', escapeHtml(result === null ? 'null' : result));
        } catch (e) {
            showError(e);
        }
    }

    async function createOrder() {
        const name = el.newOrderName.value.trim();
        const quantity = Number(el.newOrderQuantity.value || 0);
        if (!name) {
            el.newOrderName.focus();
            return;
        }
        try {
            const created = await ScriptApi.demo.createOrder({
                name,
                quantity,
                script: el.newOrderScript.value
            });
            el.newOrderModal.hidden = true;
            el.newOrderName.value = '';
            await refreshOrders();
            const order = state.orders.find((item) => item.id === created.id) || created;
            await selectOrder(order);
            showResult('ok', '订单已创建', '#' + created.id + ' ' + escapeHtml(created.name) +
                (created.scriptKey ? '\n脚本 key：' + escapeHtml(created.scriptKey) : ''));
        } catch (e) {
            showError(e);
        }
    }

    // ---------------- 事件 ----------------

    el.code.addEventListener('input', syncGutter);
    el.code.addEventListener('scroll', () => {
        el.gutter.style.transform = 'translateY(' + (-el.code.scrollTop) + 'px)';
    });

    el.modeSwitch.addEventListener('click', (event) => {
        const button = event.target.closest('button[data-mode]');
        if (button && button.dataset.mode !== state.mode) {
            setMode(button.dataset.mode, false);
        }
    });

    el.btnCompile.addEventListener('click', doCompile);
    el.btnSave.addEventListener('click', doSave);
    el.btnDraft.addEventListener('click', doDraft);
    el.btnPublish.addEventListener('click', doPublish);
    el.btnRun.addEventListener('click', doRun);

    el.btnCopyKey.addEventListener('click', async () => {
        if (!state.key) {
            return;
        }
        try {
            await navigator.clipboard.writeText(state.key);
            el.btnCopyKey.textContent = '已复制';
            setTimeout(() => {
                el.btnCopyKey.textContent = '复制';
            }, 1200);
        } catch (e) {
            showResult('info', '请手工复制', escapeHtml(state.key));
        }
    });

    el.btnNewOrder.addEventListener('click', () => {
        el.newOrderModal.hidden = false;
        el.newOrderName.focus();
    });
    el.btnCancelOrder.addEventListener('click', () => {
        el.newOrderModal.hidden = true;
    });
    el.btnCreateOrder.addEventListener('click', createOrder);
    el.newOrderModal.addEventListener('click', (event) => {
        if (event.target === el.newOrderModal) {
            el.newOrderModal.hidden = true;
        }
    });

    // ---------------- 启动 ----------------

    const params = new URLSearchParams(window.location.search);
    const initialMode = params.get('mode') === 'legacy' ? 'legacy' : 'modern';

    syncGutter();
    setMode(initialMode, true);
})();
