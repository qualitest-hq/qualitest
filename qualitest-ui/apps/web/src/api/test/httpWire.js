import request from '@/utils/request'

/**
 * 调试台把 path、query、Cookie 和可序列化正文交给服务端装箱。
 * {{…}} 保持原文。调用方拿到结果后再替换：未定义当成空串。
 * form-data 文件与 binary 仍由浏览器组。
 */
export function packHttpWire(payload) {
  return request({
    url: '/test/http-wire',
    method: 'post',
    data: payload,
  })
}
