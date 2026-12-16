package com.qualitest.plugin.audit;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.project.domain.TestPluginAudit;
import com.qualitest.project.service.ITestPluginAuditService;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginAuditRecorder：写库失败只吞掉，不向外抛；详情脱敏；生命周期包装在 recorder 被 mock 时仍执行业务。
 *
 * 边界：insert 抛 RuntimeException 时 recordLifecycle 仍正常返回；生命周期详情不写入入参摘要。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginAuditRecorderTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginAuditRecorderTest {

    @Mock
    private ITestPluginAuditService auditService;
    @Mock
    private PlatformTransactionManager transactionManager;

    @InjectMocks
    private PluginAuditRecorder recorder;

    /**
     * 前提：独立事务能开启，但 insert 抛错。
     * 期望：recordLifecycle 不向外抛。
     */
    @Test
    @Order(1)
    @DisplayName("写库失败不阻断业务")
    void recordLifecycle_swallowsInsertFailure() {
        TransactionStatus status = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any(TransactionDefinition.class))).thenReturn(status);
        doThrow(new RuntimeException("db down")).when(auditService).insertTestPluginAudit(any(TestPluginAudit.class));

        assertDoesNotThrow(() -> recorder.recordLifecycle(
                "enable", 1L, 2L, "qualitest.x", "示例",
                false, "GATE_DENIED", "总闸未开", Map.of("password", "secret"), 12L));
    }

    /**
     * 前提：启用失败详情里带 password。
     * 期望：落库 JSON 里密钥被打成 ***。
     */
    @Test
    @Order(2)
    @DisplayName("启用失败详情脱敏后落库")
    void recordLifecycle_redactsSecretInDetail() {
        TransactionStatus status = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any(TransactionDefinition.class))).thenReturn(status);

        recorder.recordLifecycle(
                "enable", 1L, 2L, "qualitest.x", "示例",
                false, "GATE_DENIED", "总闸未开", Map.of("password", "secret", "bindAlias", "demo"), 8L);

        ArgumentCaptor<TestPluginAudit> captor = ArgumentCaptor.forClass(TestPluginAudit.class);
        verify(auditService).insertTestPluginAudit(captor.capture());
        String detail = captor.getValue().getDetailJson();
        assertTrue(detail.contains("***"));
        assertTrue(detail.contains("demo"));
        assertEquals(0, captor.getValue().getOk());
        assertTrue(!detail.contains("secret"));
        assertEquals(null, captor.getValue().getArgsSummary());
    }

    /**
     * 前提：mock 掉 recorder，around 仍执行业务。
     * 期望：失败时调用 recordLifecycle，并把插件原因码带上。
     */
    @Test
    @Order(3)
    @DisplayName("around 在 mock recorder 上仍执行业务并记失败")
    void aroundUnchecked_recordsFailureOnMock() {
        PluginAuditRecorder mockRecorder = mock(PluginAuditRecorder.class);
        PluginAuditRecorder.LifecycleTicket ticket =
                new PluginAuditRecorder.LifecycleTicket("enable", "INVOKE_FAILED");
        ticket.projectId = 1L;
        ticket.envId = 2L;
        ticket.pluginId = "p.x";
        PluginException ex = new PluginException(PluginErrorCode.GATE_DENIED, "总闸未开");

        PluginException thrown = assertThrows(PluginException.class, () ->
                PluginAuditRecorder.aroundUnchecked(mockRecorder, ticket, () -> {
                    throw ex;
                }));
        assertEquals(ex, thrown);
        verify(mockRecorder).recordLifecycle(eq("enable"), eq(1L), eq(2L), eq("p.x"), isNull(),
                eq(false), eq("GATE_DENIED"), eq("总闸未开"), any(), anyLong());
    }
}
