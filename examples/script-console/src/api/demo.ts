import { jsonInit, request } from './client';
import type { CreateOrderRequest, OrderVO, RunOrderResult } from './types';

/**
 * 示例应用自己的业务接口（不是框架的）。
 *
 * 刻意不做响应信封：框架的信封只约束脚本接口。界面里也就分别处理
 * —— 脚本接口走 unwrap，业务接口直接用原始返回。
 */
export const demoApi = {
    listOrders: () => request('/demo/orders') as Promise<OrderVO[]>,

    createOrder: (body: CreateOrderRequest) =>
        request('/demo/orders', jsonInit('POST', body)) as Promise<OrderVO>,

    changeOrderScript: (id: number, script: string) =>
        request(`/demo/orders/${id}/script`, jsonInit('PUT', { script })) as Promise<OrderVO>,

    runOrder: (id: number, operator: string) =>
        request(
            `/demo/orders/${id}/run?operator=${encodeURIComponent(operator || 'demo')}`,
            jsonInit('POST')
        ) as Promise<RunOrderResult>
};
