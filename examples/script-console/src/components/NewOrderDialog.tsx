import { useEffect, useRef, useState } from 'react';
import type { CreateOrderRequest } from '../api/types';

interface Props {
    busy: boolean;
    onClose: () => void;
    onCreate: (form: CreateOrderRequest) => Promise<boolean>;
}

const DEFAULT_SCRIPT = `def execute(String operator) {
    return "订单[" + order.name + "] 数量 " + order.quantity + "，操作人：" + operator
}`;

export function NewOrderDialog({ busy, onClose, onCreate }: Props) {
    const [name, setName] = useState('');
    const [quantity, setQuantity] = useState('1');
    const [script, setScript] = useState(DEFAULT_SCRIPT);
    const nameRef = useRef<HTMLInputElement>(null);

    useEffect(() => {
        const onKeyDown = (event: KeyboardEvent) => {
            if (event.key === 'Escape') {
                onClose();
            }
        };
        window.addEventListener('keydown', onKeyDown);
        return () => window.removeEventListener('keydown', onKeyDown);
    }, [onClose]);

    const submit = () => {
        const trimmed = name.trim();
        if (!trimmed) {
            nameRef.current?.focus();
            return;
        }
        void onCreate({
            name: trimmed,
            quantity: Number(quantity || 0),
            script
        });
    };

    return (
        <div
            className="modal"
            role="dialog"
            aria-modal="true"
            aria-label="新建订单"
            onClick={(event) => {
                if (event.target === event.currentTarget) {
                    onClose();
                }
            }}
        >
            <div className="modal-card">
                <h3>新建订单</h3>

                <label>
                    名称
                    <input
                        ref={nameRef}
                        type="text"
                        autoFocus
                        placeholder="例如：A4 纸"
                        value={name}
                        onChange={(event) => setName(event.target.value)}
                    />
                </label>

                <label>
                    数量
                    <input
                        type="number"
                        min="0"
                        value={quantity}
                        onChange={(event) => setQuantity(event.target.value)}
                    />
                </label>

                <label>
                    脚本正文
                    <textarea
                        rows={8}
                        spellCheck={false}
                        value={script}
                        onChange={(event) => setScript(event.target.value)}
                    />
                </label>

                <div className="modal-actions">
                    <button type="button" className="btn" onClick={onClose}>
                        取消
                    </button>
                    <button type="button" className="btn primary" disabled={busy} onClick={submit}>
                        创建
                    </button>
                </div>
            </div>
        </div>
    );
}
