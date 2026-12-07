import type { ReactNode } from 'react';

interface Props {
    title: string;
    extra?: ReactNode;
}

/** 面板标题栏：三栏里每个面板都是同一副骨架，抽出来免得各写一遍 */
export function PanelHeader({ title, extra }: Props) {
    return (
        <div className="panel-head">
            <h2>{title}</h2>
            {extra != null && <span className="count">{extra}</span>}
        </div>
    );
}
