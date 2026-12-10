package com.qualitest.flow.http;

/**
 * 绑定了项目接口的 HTTP 节点不在节点上保存路径和方法。
 * 路径在接口 apiPath，方法在接口 request_config.method。
 * 规范化、暂存合并时删掉节点 data 里的 apiName、apiPath、httpMethod，跑流不读这些副本。
 * 外联 HTTP（http-external）不调用本类，使用节点自己的 url / method。
 */
public final class FlowHttpNodePathSupport {

    private FlowHttpNodePathSupport() {
    }

    /** 从节点 data 删除 apiName、apiPath 与 httpMethod。 */
    public static void stripNodeApiPath(java.util.Map<String, Object> data) {
        if (data == null) {
            return;
        }
        data.remove("apiName");
        data.remove("apiPath");
        data.remove("httpMethod");
    }
}
