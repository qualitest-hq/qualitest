import request from '@/utils/request'

/**
 * 调试台把 path、query、Cookie 交给服务端拼成 URL 和请求头。
 * {{…}} 保持原文。调用方拿到结果后再替换：未定义当成空串。
 * 请求体不进这个接口。
 */
export function packHttpWire(payload) {
  return request({
    url: '/test/http-wire',
    method: 'post',
    data: payload,
  })
}
