package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ConversionDiagnosisServiceTest
{
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private PracticalAttachmentConversionService attachmentConversionService;
    @Mock private PracticalPreviewRetryService practicalPreviewRetryService;
    @Mock private CountyExamPreviewRetryService countyExamPreviewRetryService;

    private Map<String, Object> healthSnapshot;
    private ConversionDiagnosisService service;

    @BeforeEach
    void setUp()
    {
        healthSnapshot = new LinkedHashMap<>();
        healthSnapshot.put("healthy", Boolean.TRUE);
        healthSnapshot.put("serviceAvailable", Boolean.TRUE);
        healthSnapshot.put("processCount", 2);
        healthSnapshot.put("lastProcessProbeError", "");
        healthSnapshot.put("unhealthyReason", "");

        service = new ConversionDiagnosisService()
        {
            @Override
            protected Map<String, Object> probeHealthSnapshot()
            {
                return healthSnapshot;
            }
        };
        ReflectionTestUtils.setField(service, "jdbcTemplate", jdbcTemplate);
        ReflectionTestUtils.setField(service, "attachmentConversionService", attachmentConversionService);
        ReflectionTestUtils.setField(service, "practicalPreviewRetryService", practicalPreviewRetryService);
        ReflectionTestUtils.setField(service, "countyExamPreviewRetryService", countyExamPreviewRetryService);
    }

    @Test
    void collectConversionDetectsZombieBacklogAndAggregatesDetails()
    {
        ThreadPoolTaskExecutor taskExecutor = mock(ThreadPoolTaskExecutor.class);
        ThreadPoolExecutor rawExecutor = mock(ThreadPoolExecutor.class);
        BlockingQueue<Runnable> emptyQueue = new LinkedBlockingQueue<>(100);
        when(taskExecutor.getThreadPoolExecutor()).thenReturn(rawExecutor);
        when(rawExecutor.getActiveCount()).thenReturn(0);
        when(rawExecutor.getQueue()).thenReturn(emptyQueue);
        when(rawExecutor.getPoolSize()).thenReturn(2);
        when(rawExecutor.getCorePoolSize()).thenReturn(2);
        when(rawExecutor.getMaximumPoolSize()).thenReturn(2);
        when(rawExecutor.getCompletedTaskCount()).thenReturn(10L);
        when(rawExecutor.getTaskCount()).thenReturn(10L);

        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class))).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("practical_version_id IS NULL"))
            {
                return 2L;
            }
            return 0L;
        });

        when(jdbcTemplate.queryForList(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("activeWaitingCount"))
            {
                Map<String, Object> summary = new LinkedHashMap<>();
                summary.put("activeWaitingCount", 0L);
                summary.put("stuckCount", 12L);
                summary.put("exhaustedCount", 42L);
                summary.put("failed24hCount", 3L);
                summary.put("failed7dCount", 5L);
                summary.put("unconvertibleCount", 2L);
                summary.put("unconvertible24hCount", 1L);
                summary.put("recoverableCount", 45L);
                return Collections.singletonList(summary);
            }
            if (sql.contains("AS totalAbnormal"))
            {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("deptName", "石浦中学");
                row.put("lessonId", 991029L);
                row.put("lessonTitle", "云计算");
                row.put("entryYear", "2026");
                row.put("classCode", "1");
                row.put("totalAbnormal", 42L);
                return Collections.singletonList(row);
            }
            if (sql.contains("AS unconvertibleFlag"))
            {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("errorMessage", "该文件无法转换为预览，请检查文件是否损坏");
                row.put("unconvertibleFlag", 1L);
                row.put("total", 2L);
                row.put("lastTime", "2026-11-20 10:00:00");
                return Collections.singletonList(row);
            }
            return Collections.emptyList();
        });

        Map<String, Object> result = service.collectConversion(taskExecutor);

        assertEquals(Boolean.TRUE, result.get("available"));
        assertEquals(Boolean.TRUE, result.get("zombieBacklog"));
        assertEquals(12L, result.get("attachmentStuckCount"));
        assertEquals(42L, result.get("attachmentExhaustedCount"));
        assertEquals(45L, result.get("attachmentRecoverableCount"));
        assertEquals(2L, result.get("legacyRecoverableCount"));
        assertEquals(47L, result.get("recoverableTotalCount"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> problemClasses = (List<Map<String, Object>>) result.get("problemClasses");
        assertEquals(1, problemClasses.size());
        assertEquals("石浦中学", problemClasses.get(0).get("deptName"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> errorBreakdown = (List<Map<String, Object>>) result.get("errorBreakdown");
        assertEquals(1, errorBreakdown.size());
        assertEquals(Boolean.TRUE, errorBreakdown.get(0).get("unconvertible"));
        assertEquals(2L, errorBreakdown.get(0).get("total"));

        ArgumentCaptor<String> listSqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, org.mockito.Mockito.atLeastOnce()).queryForList(listSqlCaptor.capture());
        assertTrue(listSqlCaptor.getAllValues().stream()
                .anyMatch(s -> s.contains("activeWaitingCount")
                        && s.contains("作品页数必须在1至50页之间")
                        && s.contains("加密 PDF 无法生成页图")));

        ArgumentCaptor<String> countSqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, org.mockito.Mockito.atLeastOnce()).queryForObject(countSqlCaptor.capture(), eq(Long.class));
        assertTrue(countSqlCaptor.getAllValues().stream()
                .anyMatch(s -> s.contains("biz_county_exam_answer")
                        && s.contains("作品页数必须在1至50页之间")
                        && s.contains("加密 PDF 无法生成页图")));
    }

    @Test
    void recoverBlocksWhenLibreOfficeUnhealthyOrProbeFailed()
    {
        // 场景 A：进程存在但整体健康标志为 false
        healthSnapshot.put("healthy", Boolean.FALSE);
        healthSnapshot.put("unhealthyReason", "长期无成功转换");

        Map<String, Object> resA = service.recoverStuckConversions(false, 24);
        assertEquals(Boolean.FALSE, resA.get("ok"));
        assertEquals(Boolean.TRUE, resA.get("blocked"));
        assertEquals(0, resA.get("triggeredCount"));

        // 场景 B：进程数为 0 且系统命令探测报错
        healthSnapshot.put("healthy", Boolean.TRUE);
        healthSnapshot.put("processCount", 0);
        healthSnapshot.put("lastProcessProbeError", "Cannot run program ps");

        Map<String, Object> resB = service.recoverStuckConversions(false, 24);
        assertEquals(Boolean.FALSE, resB.get("ok"));
        assertEquals(Boolean.TRUE, resB.get("blocked"));
        assertEquals(0, resB.get("triggeredCount"));

        verify(attachmentConversionService, never()).retry(anyLong(), anyBoolean(), anyBoolean());
        verify(practicalPreviewRetryService, never()).retryAfterOfficeRecovered();
        verify(countyExamPreviewRetryService, never()).retryAfterOfficeRecovered();
    }

    @Test
    void recoverSkipsUnconvertibleByDefaultAndCountsSummary()
    {
        List<Map<String, Object>> rows = Arrays.asList(
                candidateRow(101L, 0L),
                candidateRow(102L, 1L),
                candidateRow(103L, 0L)
        );
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        when(jdbcTemplate.queryForList(sqlCaptor.capture())).thenReturn(rows);

        when(attachmentConversionService.retry(101L, true, false)).thenReturn(true);
        when(attachmentConversionService.retry(103L, true, false)).thenReturn(false);

        Map<String, Object> legacySummary = new LinkedHashMap<>();
        legacySummary.put("matchedCount", 1);
        legacySummary.put("triggeredCount", 1);
        legacySummary.put("skippedCount", 0);
        when(practicalPreviewRetryService.retryAfterOfficeRecovered()).thenReturn(legacySummary);

        Map<String, Object> countySummary = new LinkedHashMap<>();
        countySummary.put("matchedCount", 0);
        countySummary.put("triggeredCount", 0);
        countySummary.put("skippedCount", 0);
        when(countyExamPreviewRetryService.retryAfterOfficeRecovered()).thenReturn(countySummary);

        Map<String, Object> result = service.recoverStuckConversions(false, 24);

        assertTrue(sqlCaptor.getValue().contains("INTERVAL 24 HOUR"));
        assertEquals(Boolean.TRUE, result.get("ok"));
        assertEquals(Boolean.FALSE, result.get("blocked"));
        assertEquals(3, result.get("matchedCount"));
        assertEquals(2, result.get("triggeredCount"));
        assertEquals(1, result.get("skippedCount"));
        assertEquals(1, result.get("skippedUnconvertibleCount"));

        verify(attachmentConversionService, never()).retry(eq(102L), anyBoolean(), anyBoolean());
    }

    @Test
    void recoverIncludesUnconvertibleWhenExplicitlyEnabled()
    {
        List<Map<String, Object>> rows = Arrays.asList(
                candidateRow(101L, 0L),
                candidateRow(102L, 1L)
        );
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        when(jdbcTemplate.queryForList(sqlCaptor.capture())).thenReturn(rows);

        when(attachmentConversionService.retry(101L, true, true)).thenReturn(true);
        when(attachmentConversionService.retry(102L, true, true)).thenReturn(true);
        lenient().when(practicalPreviewRetryService.retryAfterOfficeRecovered()).thenReturn(Collections.emptyMap());
        lenient().when(countyExamPreviewRetryService.retryAfterOfficeRecovered()).thenReturn(Collections.emptyMap());

        Map<String, Object> result = service.recoverStuckConversions(true, null);

        assertFalse(sqlCaptor.getValue().contains("HOUR"));
        assertEquals(Boolean.TRUE, result.get("ok"));
        assertEquals(Boolean.FALSE, result.get("blocked"));
        assertEquals(2, result.get("matchedCount"));
        assertEquals(2, result.get("triggeredCount"));
        assertEquals(0, result.get("skippedCount"));
        assertEquals(0, result.get("skippedUnconvertibleCount"));

        verify(attachmentConversionService).retry(102L, true, true);
    }

    private Map<String, Object> candidateRow(Long attachmentId, long isUnconv)
    {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("attachmentId", attachmentId);
        row.put("isUnconv", isUnconv);
        return row;
    }
}
