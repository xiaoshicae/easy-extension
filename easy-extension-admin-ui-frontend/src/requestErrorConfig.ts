import type { RequestConfig } from '@umijs/max';
import { message } from 'antd';

/** 后端响应格式，见 Response.java */
interface ResponseStructure {
  data: unknown;
  code: string;
  msg: string;
}

const SUCCESS_CODE = 'A00000';

const FALLBACK_MESSAGE = '请求失败，请重试';

/**
 * 错误处理
 * @doc https://umijs.org/docs/max/request#配置
 */
export const errorConfig: RequestConfig = {
  errorConfig: {
    errorHandler: (error: any, opts: any) => {
      if (opts?.skipErrorHandler) throw error;
      // 有响应时优先展示后端给出的原因，没有响应说明网络不通或请求未发出
      const reason = (error.response?.data as ResponseStructure | undefined)?.msg;
      message.error(
        error.response
          ? `${reason || FALLBACK_MESSAGE} (${error.response.status})`
          : FALLBACK_MESSAGE,
      );
    },
  },

  responseInterceptors: [
    (response) => {
      // 状态码正常但不是后端的成功响应，例如网关返回的登录页
      const body = response.data as ResponseStructure | undefined;
      if (body?.code !== SUCCESS_CODE) {
        message.error(body?.msg || FALLBACK_MESSAGE);
      }
      return response;
    },
  ],
};
