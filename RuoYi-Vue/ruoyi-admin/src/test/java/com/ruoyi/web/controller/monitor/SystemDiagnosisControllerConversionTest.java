package com.ruoyi.web.controller.monitor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.ruoyi.framework.web.domain.Server;

class SystemDiagnosisControllerConversionTest
{
    private final SystemDiagnosisController controller = new SystemDiagnosisController();

    @Test
    void buildHealthReportsUnhealthyEngineProbeErrorZombieBacklogAndAttachmentFailures()
    {
        Server server = new Server();
        Map<String, Object> cache = Collections.singletonMap("available", Boolean.TRUE);

        Map<String, Object> libreOffice = new LinkedHashMap<>();
        libreOffice.put("healthy", Boolean.FALSE);
        libreOffice.put("serviceAvailable", Boolean.FALSE);
        libreOffice.put("processCount", -1);
        libreOffice.put("unhealthyReason", "进程探测失败，无法执行系统命令");
        libreOffice.put("lastProcessProbeError", "IOException: jspawnhelper");

        Map<String, Object> conversion = new LinkedHashMap<>();
        conversion.put("libreOffice", libreOffice);
        conversion.put("zombieBacklog", Boolean.TRUE);
        conversion.put("attachmentStuckCount", 10L);
        conversion.put("attachmentExhaustedCount", 32L);
        conversion.put("attachmentRecoverableCount", 42L);
        conversion.put("attachmentFailed7dCount", 3L);
        conversion.put("queueSize", 0L);

        Map<String, Object> health = controller.buildHealth(
                server,
                cache,
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                conversion,
                24
        );

        assertEquals("warning", health.get("level"));
        @SuppressWarnings("unchecked")
        List<String> risks = (List<String>) health.get("risks");
        assertTrue(risks.stream().anyMatch(msg -> msg.contains("LibreOffice 健康检查异常")));
        assertTrue(risks.stream().anyMatch(msg -> msg.contains("LibreOffice 系统进程探测异常")));
        assertTrue(risks.stream().anyMatch(msg -> msg.contains("卡死或耗尽重试的有效作品")));
        assertTrue(risks.stream().anyMatch(msg -> msg.contains("存在文档预览转换失败记录")));
    }

    @Test
    void buildHealthStaysStableWhenConversionIsHealthyAndClean()
    {
        Server server = new Server();
        Map<String, Object> cache = Collections.singletonMap("available", Boolean.TRUE);

        Map<String, Object> libreOffice = new LinkedHashMap<>();
        libreOffice.put("healthy", Boolean.TRUE);
        libreOffice.put("serviceAvailable", Boolean.TRUE);
        libreOffice.put("processCount", 2);
        libreOffice.put("unhealthyReason", "");
        libreOffice.put("lastProcessProbeError", "");
        libreOffice.put("excessiveProcesses", Boolean.FALSE);

        Map<String, Object> conversion = new LinkedHashMap<>();
        conversion.put("libreOffice", libreOffice);
        conversion.put("zombieBacklog", Boolean.FALSE);
        conversion.put("attachmentStuckCount", 0L);
        conversion.put("attachmentExhaustedCount", 0L);
        conversion.put("attachmentRecoverableCount", 0L);
        conversion.put("attachmentFailed7dCount", 0L);
        conversion.put("dailyFailedCount", 0L);
        conversion.put("countyFailedCount", 0L);
        conversion.put("queueSize", 0L);

        Map<String, Object> health = controller.buildHealth(
                server,
                cache,
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                conversion,
                24
        );

        assertEquals("stable", health.get("level"));
        @SuppressWarnings("unchecked")
        List<String> risks = (List<String>) health.get("risks");
        assertTrue(risks.isEmpty());
    }

    @Test
    void buildReportIncludesEngineStatusStuckExhaustedAndRecoverableCounts()
    {
        Map<String, Object> libreOffice = new LinkedHashMap<>();
        libreOffice.put("healthy", Boolean.FALSE);
        libreOffice.put("unhealthyReason", "进程探测失败，无法执行系统命令");
        libreOffice.put("processCount", -1);
        libreOffice.put("sinceLastSuccessMs", -1L);

        Map<String, Object> conversion = new LinkedHashMap<>();
        conversion.put("libreOffice", libreOffice);
        conversion.put("activeCount", 0);
        conversion.put("queueSize", 0);
        conversion.put("attachmentStuckCount", 10L);
        conversion.put("attachmentExhaustedCount", 32L);
        conversion.put("recoverableTotalCount", 42L);

        Map<String, Object> health = new LinkedHashMap<>();
        health.put("title", "发现需要关注的运行信号");

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("diagnosisHours", 24);
        data.put("health", health);
        data.put("server", new Server());
        data.put("conversion", conversion);
        data.put("onlineCount", 12L);

        String report = controller.buildReport(data, Collections.emptyList(), Collections.emptyList());

        assertTrue(report.contains("引擎异常"));
        assertTrue(report.contains("卡死 10"));
        assertTrue(report.contains("耗尽重试 32"));
        assertTrue(report.contains("可恢复 42"));
    }
}
