import type { ResultMessage } from '../api/types';

interface Props {
    result: ResultMessage | null;
}

export function ResultPanel({ result }: Props) {
    if (!result) {
        return (
            <div className="result">
                <div className="result-empty">结果会显示在这里</div>
            </div>
        );
    }

    return (
        <div className="result">
            <div className="result-head">
                <span className={`badge ${result.kind}`}>{result.title}</span>
            </div>
            {result.body && (
                <pre>
                    {result.code && <span className="err-code">{result.code}</span>}
                    {result.code ? ' ' : ''}
                    {result.body}
                </pre>
            )}
        </div>
    );
}
