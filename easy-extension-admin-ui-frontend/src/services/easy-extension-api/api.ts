import { request } from '@umijs/max';
import { resolveBasePath } from './util';

/** 单页条数，与后端允许的上限一致 (Consts.DEFAULT_MAX_PAGINATION_LIMIT) */
const PAGE_SIZE = 500;

const get = <T>(path: string, params?: Record<string, number>) =>
  request<T>(`${resolveBasePath()}/easy-extension-api${path}`, { method: 'GET', params });

/** 逐页取完整个列表：搜索和分页都在浏览器里做，缺一页就会搜不到 */
const getAll = async <T>(path: string): Promise<{ data: T[] }> => {
  const data: T[] = [];
  for (;;) {
    const page = await get<{ data: T[]; total: number }>(path, {
      offset: data.length,
      limit: PAGE_SIZE,
    });
    data.push(...page.data);
    if (page.data.length === 0 || data.length >= page.total) {
      return { data };
    }
  }
};

/** 配置信息 */
export const getConfigInfo = () => get<{ data: API.ConfigInfo }>('/config-info');

/** 全部扩展点 */
export const getAllExtensionPoints = () => getAll<API.ExtensionPointInfo>('/extension-points');

/** 全部能力 */
export const getAllAbilities = () => getAll<API.AbilityInfo>('/abilities');

/** 全部业务 */
export const getAllBusiness = () => getAll<API.BusinessInfo>('/businesses');
