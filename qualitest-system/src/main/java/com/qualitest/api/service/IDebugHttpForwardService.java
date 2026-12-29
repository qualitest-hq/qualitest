package com.qualitest.api.service;

import com.qualitest.api.params.DebugHttpForwardParams;
import com.qualitest.api.params.DebugHttpWirePackParams;
import com.qualitest.api.result.DebugHttpForwardResult;
import com.qualitest.api.result.DebugHttpWirePackResult;

/**
 * API 调试 HTTP 转发与调试台装箱。
 * 装箱只拼 URL、请求头和可序列化正文，不真正发出请求。
 */
public interface IDebugHttpForwardService {

  DebugHttpForwardResult forward(DebugHttpForwardParams params);

  /**
   * 调试台拼 URL、请求头和可序列化正文。不替换 {{…}}。
   * form-data 文件与 binary 仍由浏览器组。
   */
  DebugHttpWirePackResult packWire(DebugHttpWirePackParams params);
}
