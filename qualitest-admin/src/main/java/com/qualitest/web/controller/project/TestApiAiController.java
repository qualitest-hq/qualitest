package com.qualitest.web.controller.project;

import com.qualitest.ai.scenario.apidesign.ApiDesignAgent;
import com.qualitest.ai.scenario.apidesign.model.ApiDesignRequest;
import com.qualitest.web.ai.AiSseStreamSupport;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.service.ITestProjectMemberService;
import lombok.AllArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** AI API 助手 HTTP 接口：流式设计对话。 */
@RestController
@RequestMapping("/project/testProjectApi/ai")
@AllArgsConstructor
public class TestApiAiController extends BaseController {

    private static final long SSE_TIMEOUT_MS = 300_000L;

    private final ApiDesignAgent apiDesignAgent;
    private final ITestProjectMemberService testProjectMemberService;

    /**
     * SSE 流式 API 设计：推送过程事件与最终结果。
     * 客户端断连或超时会置取消标志；业务线程尽量把已产生的助手半成品写入会话后再结束。
     * 事件含 session（会话 id）、token / thinking、tool_start / tool_end、done（可含 toolTrace、interrupted）、error。
     * 需接口工作台 AI 权限。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query')")
    @PostMapping(value = "/design/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter designStream(@RequestBody ApiDesignRequest request) {
        if (request.getTestProjectId() != null) {
            testProjectMemberService.requireCapability(request.getTestProjectId(), TestProjectMemberPerm.AI_API_DESIGN);
        }
        Long userId = getUserId();
        return AiSseStreamSupport.openDesignStream(
                SSE_TIMEOUT_MS,
                "api-design-ai-stream",
                "AI API 助手请求失败",
                (listener, cancelled) -> apiDesignAgent.design(request, userId, listener, cancelled));
    }
}
