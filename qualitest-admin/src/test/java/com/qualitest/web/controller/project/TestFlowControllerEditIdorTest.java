package com.qualitest.web.controller.project;

import com.qualitest.flow.diagnose.ApiFlowHealthPersistService;
import com.qualitest.flow.diagnose.ApiFlowReferenceScanService;
import com.qualitest.flow.sync.FlowEditLeaseService;
import com.qualitest.project.domain.TestFlow;
import com.qualitest.project.service.ITestFlowService;
import com.qualitest.project.service.ITestProjectMemberService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测谁：修改测试流时的项目归属。
 * 边界：请求体可以把项目 id 写成调用者自己的项目，但流属于另一项目时，交给写库的实体仍使用库中项目 id。
 * 单跑：mvn test -DskipTests=false -pl qualitest-admin -am -Dtest=TestFlowControllerEditIdorTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TestFlowControllerEditIdorTest {

    @Mock
    private ITestFlowService testFlowService;
    @Mock
    private ITestProjectMemberService testProjectMemberService;
    @Mock
    private ApiFlowReferenceScanService apiFlowReferenceScanService;
    @Mock
    private ApiFlowHealthPersistService apiFlowHealthPersistService;
    @Mock
    private FlowEditLeaseService flowEditLeaseService;

    @InjectMocks
    private TestFlowController controller;

    /**
     * 前提：流 11 属于项目 99；请求体把 testProjectId 填成调用者自己的项目 1。
     * 期望：交给 Service 的实体 testProjectId 仍是 99。
     */
    @Test
    @Order(1)
    @DisplayName("改流时忽略请求体项目 id，钉在库中所属项目")
    void edit_pinsStoredProjectId() {
        when(testFlowService.selectTestFlowById(11L)).thenReturn(TestFlow.builder()
                .testFlowId(11L)
                .testProjectId(99L)
                .delStatus(0)
                .build());
        when(testFlowService.updateTestFlow(org.mockito.ArgumentMatchers.any(TestFlow.class))).thenReturn(1);

        TestFlow body = TestFlow.builder()
                .testFlowId(11L)
                .testProjectId(1L)
                .flowName("stolen")
                .build();
        controller.edit(body);

        ArgumentCaptor<TestFlow> captor = ArgumentCaptor.forClass(TestFlow.class);
        verify(testFlowService).updateTestFlow(captor.capture());
        assertEquals(99L, captor.getValue().getTestProjectId());
        assertEquals(11L, captor.getValue().getTestFlowId());
    }
}
