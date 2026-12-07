import type { OrderVO } from '../api/types';
import { PanelHeader } from './PanelHeader';

interface Props {
    orders: OrderVO[];
    activeId: number | null;
    onSelect: (order: OrderVO) => void;
    onRun: (order: OrderVO) => void;
    onNew: () => void;
}

export function OrderPanel({ orders, activeId, onSelect, onRun, onNew }: Props) {
    return (
        <section className="panel">
            <PanelHeader title="业务对象" extra={orders.length} />

            <div className="list">
                {orders.length === 0 && <p className="hint">没有业务对象，先新建一个</p>}
                {orders.map((order) => (
                    <div className="item-row" key={order.id}>
                        {/* 列表项用真 button：可聚焦、可回车触发，屏幕阅读器也认 */}
                        <button
                            type="button"
                            className={`item${activeId === order.id ? ' active' : ''}`}
                            aria-label={`订单 ${order.id}`}
                            onClick={() => onSelect(order)}
                        >
                            <div className="name">
                                #{order.id} {order.name || '未命名'}
                            </div>
                            {/* CONTENT 模式的业务对象拿不到 key（正文就在对象上），
                                这时按「正文随对象加载」显示，而不是误报成「无脚本」 */}
                            <div className="sub">
                                {order.scriptKey || (order.content ? '正文随对象加载' : '（无脚本）')}
                            </div>
                        </button>
                        <button
                            type="button"
                            className="mini-run"
                            title="调用业务接口执行该对象的脚本"
                            onClick={() => onRun(order)}
                        >
                            执行
                        </button>
                    </div>
                ))}
            </div>

            <button type="button" className="text-btn" onClick={onNew}>
                + 新建订单
            </button>
        </section>
    );
}
