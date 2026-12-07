import type { Mode } from '../api/types';
import type { Connection } from '../hooks/useScriptConsole';

interface Props {
    mode: Mode;
    conn: Connection;
    onSwitch: (mode: Mode) => void;
}

export function TopBar({ mode, conn, onSwitch }: Props) {
    return (
        <header className="topbar">
            <div className="brand">
                <span className="logo">S</span>
                <div>
                    <div className="title">脚本维护台</div>
                    <div className="subtitle">springboot-script console</div>
                </div>
            </div>

            <div className="mode-switch" role="tablist" aria-label="接口模式">
                <button
                    type="button"
                    role="tab"
                    aria-selected={mode === 'modern'}
                    className={mode === 'modern' ? 'active' : undefined}
                    onClick={() => onSwitch('modern')}
                >
                    新接口 <code>/api/script</code>
                </button>
                <button
                    type="button"
                    role="tab"
                    aria-selected={mode === 'legacy'}
                    className={mode === 'legacy' ? 'active' : undefined}
                    onClick={() => onSwitch('legacy')}
                >
                    旧接口 <code>/api/groovy-script</code>
                </button>
            </div>

            <div className={`conn${conn.ok ? ' ok' : ' err'}`}>
                <span className="dot" />
                <span>{conn.text}</span>
            </div>
        </header>
    );
}
