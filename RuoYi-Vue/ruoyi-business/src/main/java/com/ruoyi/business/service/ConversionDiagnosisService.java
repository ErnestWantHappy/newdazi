package com.ruoyi.business.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;
import com.ruoyi.business.utils.FileConversionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

/**
 * 文档转换诊断与恢复服务：统一汇聚 LibreOffice 引擎状态、新旧附件积压、异常班级分布与一键安全恢复。
 */
@Service
public class ConversionDiagnosisService
{
    private static final Logger log = LoggerFactory.getLogger(ConversionDiagnosisService.class);
    private static final int STUCK_MINUTES = 10;
    private static final int MAX_RECOVER_BATCH = 200;

    private static final String CURRENT_MEDIA_SCOPE_SQL =
            "FROM biz_practical_attachment att "
                    + "INNER JOIN biz_practical_submission_version v ON v.version_id = att.version_id "
                    + "WHERE v.version_status = 'CURRENT' "
                    + "AND att.file_kind IN ('OFFICE', 'PDF', 'IMAGE') ";

    private static final String IS_UNCONVERTIBLE_SQL =
            "(COALESCE(att.preview_error_message, '') LIKE '%该文件无法转换为预览%' "
                    + "OR COALESCE(att.normalized_error_message, '') LIKE '%该文件无法转换为预览%' "
                    + "OR COALESCE(att.preview_error_message, '') LIKE '%作品页数必须在1至50页之间%' "
                    + "OR COALESCE(att.normalized_error_message, '') LIKE '%作品页数必须在1至50页之间%' "
                    + "OR COALESCE(att.preview_error_message, '') LIKE '%加密 PDF 无法生成页图%' "
                    + "OR COALESCE(att.normalized_error_message, '') LIKE '%加密 PDF 无法生成页图%')";

    private static final String IS_FAILED_SQL =
            "(att.normalized_status = 'failed' OR (att.file_kind = 'OFFICE' AND att.preview_status = 'failed'))";

    private static final String IS_WAITING_SQL =
            "(att.normalized_status IN ('pending', 'converting') "
                    + "OR (att.file_kind = 'OFFICE' AND att.preview_status IN ('pending', 'converting')))";

    private static final String REF_TIME_SQL =
            "COALESCE(att.normalized_last_retry_time, att.preview_last_retry_time, att.update_time, att.create_time)";

    private static final String STUCK_TIME_SQL =
            "(" + REF_TIME_SQL + " <= DATE_SUB(NOW(), INTERVAL " + STUCK_MINUTES + " MINUTE))";

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private PracticalAttachmentConversionService attachmentConversionService;

    @Autowired(required = false)
    private PracticalPreviewRetryService practicalPreviewRetryService;

    @Autowired(required = false)
    private CountyExamPreviewRetryService countyExamPreviewRetryService;

    public Map<String, Object> collectConversion(ThreadPoolTaskExecutor conversionExecutor)
    {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("libreOffice", probeHealthSnapshot());

        int activeCount = 0;
        int queueSize = 0;
        if (conversionExecutor == null)
        {
            data.put("available", Boolean.FALSE);
        }
        else
        {
            ThreadPoolExecutor executor = conversionExecutor.getThreadPoolExecutor();
            activeCount = executor.getActiveCount();
            queueSize = executor.getQueue().size();
            int remainingCapacity = executor.getQueue().remainingCapacity();
            data.put("available", Boolean.TRUE);
            data.put("activeCount", activeCount);
            data.put("poolSize", executor.getPoolSize());
            data.put("corePoolSize", executor.getCorePoolSize());
            data.put("maximumPoolSize", executor.getMaximumPoolSize());
            data.put("queueSize", queueSize);
            data.put("queueRemainingCapacity", remainingCapacity);
            data.put("queueCapacity", queueSize + remainingCapacity);
            data.put("completedTaskCount", executor.getCompletedTaskCount());
            data.put("taskCount", executor.getTaskCount());
        }

        // 保留旧表与区域抽测字段以兼容既有监控脚本与报告
        data.put("dailyWaitingCount", countBySql(
                "select count(1) from biz_student_answer where preview_status in ('pending','converting')"));
        data.put("dailyFailedCount", countBySql(
                "select count(1) from biz_student_answer where preview_status = 'failed'"));
        data.put("dailyFailedRecent7d", countBySql(
                "select count(1) from biz_student_answer where preview_status = 'failed' "
                        + "and coalesce(preview_last_retry_time, submit_time) >= date_sub(now(), interval 7 day)"));
        data.put("countyWaitingCount", countBySql(
                "select count(1) from biz_county_exam_answer where preview_status in ('pending','converting')"));
        data.put("countyFailedCount", countBySql(
                "select count(1) from biz_county_exam_answer where preview_status = 'failed'"));
        data.put("countyFailedRecent7d", countBySql(
                "select count(1) from biz_county_exam_answer where preview_status = 'failed' "
                        + "and coalesce(normalized_last_retry_time, preview_last_retry_time, submit_time) >= date_sub(now(), interval 7 day)"));
        data.put("previewErrorTop5", queryList(
                "select coalesce(nullif(trim(preview_error_message), ''), '未记录原因') as errorMessage, "
                        + "count(1) as total, max(coalesce(preview_last_retry_time, submit_time)) as lastTime "
                        + "from biz_student_answer where preview_status = 'failed' "
                        + "group by coalesce(nullif(trim(preview_error_message), ''), '未记录原因') "
                        + "order by total desc limit 5"));

        Map<String, Object> attSummary = queryAttachmentSummary();
        long activeWaiting = number(attSummary.get("activeWaitingCount"));
        long stuckCount = number(attSummary.get("stuckCount"));
        long exhaustedCount = number(attSummary.get("exhaustedCount"));
        long failed24h = number(attSummary.get("failed24hCount"));
        long failed7d = number(attSummary.get("failed7dCount"));
        long unconvertibleTotal = number(attSummary.get("unconvertibleCount"));
        long unconvertible24h = number(attSummary.get("unconvertible24hCount"));
        long attRecoverable = number(attSummary.get("recoverableCount"));

        long legacyRecoverable = countLegacyRecoverable();
        long countyRecoverable = countCountyRecoverable();
        long recoverableTotal = attRecoverable + legacyRecoverable + countyRecoverable;

        data.put("attachmentActiveWaitingCount", activeWaiting);
        data.put("attachmentStuckCount", stuckCount);
        data.put("attachmentExhaustedCount", exhaustedCount);
        data.put("attachmentFailed24hCount", failed24h);
        data.put("attachmentFailed7dCount", failed7d);
        data.put("attachmentUnconvertibleCount", unconvertibleTotal);
        data.put("attachmentUnconvertible24hCount", unconvertible24h);
        data.put("attachmentRecoverableCount", attRecoverable);
        data.put("legacyRecoverableCount", legacyRecoverable);
        data.put("countyRecoverableCount", countyRecoverable);
        data.put("recoverableTotalCount", recoverableTotal);
        data.put("zombieBacklog", isZombieBacklog(activeCount, queueSize, stuckCount, exhaustedCount, legacyRecoverable));
        data.put("problemClasses", queryProblemClasses());
        data.put("errorBreakdown", queryAttachmentErrorBreakdown());
        return data;
    }

    public Map<String, Object> runSelfTest()
    {
        return FileConversionUtils.runConversionSelfTest();
    }

    public Map<String, Object> recoverStuckConversions(boolean includeUnconvertible, Integer recentHours)
    {
        Map<String, Object> probe = probeHealthSnapshot();
        boolean serviceAvailable = Boolean.TRUE.equals(probe.get("serviceAvailable"));
        int processCount = probe.get("processCount") instanceof Number
                ? ((Number) probe.get("processCount")).intValue() : 0;
        String probeError = String.valueOf(probe.getOrDefault("lastProcessProbeError", ""));
        boolean healthy = Boolean.TRUE.equals(probe.get("healthy"));

        if (!serviceAvailable || processCount <= 0 || !probeError.isEmpty() || !healthy)
        {
            String reason = String.valueOf(probe.getOrDefault("unhealthyReason", ""));
            if (reason.isEmpty())
            {
                reason = !probeError.isEmpty() ? probeError : "服务未就绪";
            }
            Map<String, Object> blocked = new LinkedHashMap<>();
            blocked.put("ok", Boolean.FALSE);
            blocked.put("blocked", Boolean.TRUE);
            blocked.put("matchedCount", 0);
            blocked.put("triggeredCount", 0);
            blocked.put("skippedCount", 0);
            blocked.put("skippedUnconvertibleCount", 0);
            blocked.put("message", "当前 LibreOffice 服务不可用（" + reason + "），请先清理重启并通过转换自检后再恢复任务");
            return blocked;
        }

        List<Map<String, Object>> candidates = queryRecoverableAttachmentRows(recentHours);
        int matched = 0;
        int triggered = 0;
        int skipped = 0;
        int skippedUnconvertible = 0;
        for (Map<String, Object> row : candidates)
        {
            Long attachmentId = row.get("attachmentId") instanceof Number
                    ? ((Number) row.get("attachmentId")).longValue()
                    : null;
            if (attachmentId == null) continue;
            boolean isUnconv = number(row.get("isUnconv")) > 0L;
            if (isUnconv && !includeUnconvertible)
            {
                skippedUnconvertible++;
                continue;
            }
            matched++;
            if (attachmentConversionService != null
                    && attachmentConversionService.retry(attachmentId, true, includeUnconvertible))
            {
                triggered++;
            }
            else
            {
                skipped++;
            }
        }

        if (practicalPreviewRetryService != null)
        {
            Map<String, Object> legacy = practicalPreviewRetryService.retryAfterOfficeRecovered();
            matched += asInt(legacy.get("matchedCount"));
            triggered += asInt(legacy.get("triggeredCount"));
            skipped += asInt(legacy.get("skippedCount"));
        }
        if (countyExamPreviewRetryService != null)
        {
            Map<String, Object> county = countyExamPreviewRetryService.retryAfterOfficeRecovered();
            matched += asInt(county.get("matchedCount"));
            triggered += asInt(county.get("triggeredCount"));
            skipped += asInt(county.get("skippedCount"));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", Boolean.TRUE);
        result.put("blocked", Boolean.FALSE);
        result.put("matchedCount", matched);
        result.put("triggeredCount", triggered);
        result.put("skippedCount", skipped);
        result.put("skippedUnconvertibleCount", skippedUnconvertible);
        result.put("message", buildRecoverSummaryMessage(matched, triggered, skipped, skippedUnconvertible));
        log.info("【诊断中心一键恢复】includeUnconvertible={}, recentHours={}, matched={}, triggered={}, skipped={}, skippedUnconv={}",
                includeUnconvertible, recentHours, matched, triggered, skipped, skippedUnconvertible);
        return result;
    }

    static boolean isZombieBacklog(int activeCount, int queueSize,
                                   long stuckCount, long exhaustedCount, long legacyRecoverable)
    {
        return activeCount == 0 && queueSize == 0
                && (stuckCount > 0L || exhaustedCount > 0L || legacyRecoverable > 0L);
    }

    protected Map<String, Object> probeHealthSnapshot()
    {
        return FileConversionUtils.getHealthSnapshot();
    }

    private String buildRecoverSummaryMessage(int matched, int triggered, int skipped, int skippedUnconvertible)
    {
        if (matched == 0 && skippedUnconvertible == 0)
        {
            return "当前没有需要恢复的卡死或失败任务";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("已匹配 ").append(matched).append(" 条可恢复任务，成功触发 ")
                .append(triggered).append(" 条");
        if (skipped > 0)
        {
            sb.append("，跳过 ").append(skipped).append(" 条");
        }
        if (skippedUnconvertible > 0)
        {
            sb.append("；另有 ").append(skippedUnconvertible)
                    .append(" 份被标为“不可转换”的异常文件未包含（如需强制重转请勾选对应选项）");
        }
        return sb.toString();
    }

    private Map<String, Object> queryAttachmentSummary()
    {
        String sql = "SELECT "
                + "SUM(CASE WHEN NOT " + IS_FAILED_SQL + " AND " + IS_WAITING_SQL
                + " AND IFNULL(att.normalized_retry_count, 0) < 3 "
                + " AND (" + REF_TIME_SQL + " IS NULL OR " + REF_TIME_SQL + " > DATE_SUB(NOW(), INTERVAL " + STUCK_MINUTES + " MINUTE)) "
                + " THEN 1 ELSE 0 END) AS activeWaitingCount, "
                + "SUM(CASE WHEN NOT " + IS_UNCONVERTIBLE_SQL + " AND NOT " + IS_FAILED_SQL + " AND " + IS_WAITING_SQL
                + " AND " + STUCK_TIME_SQL + " THEN 1 ELSE 0 END) AS stuckCount, "
                + "SUM(CASE WHEN NOT " + IS_UNCONVERTIBLE_SQL + " AND (" + IS_FAILED_SQL + " OR " + IS_WAITING_SQL + ") "
                + " AND IFNULL(att.normalized_retry_count, 0) >= 3 THEN 1 ELSE 0 END) AS exhaustedCount, "
                + "SUM(CASE WHEN NOT " + IS_UNCONVERTIBLE_SQL + " AND " + IS_FAILED_SQL
                + " AND " + REF_TIME_SQL + " >= DATE_SUB(NOW(), INTERVAL 24 HOUR) THEN 1 ELSE 0 END) AS failed24hCount, "
                + "SUM(CASE WHEN NOT " + IS_UNCONVERTIBLE_SQL + " AND " + IS_FAILED_SQL
                + " AND " + REF_TIME_SQL + " >= DATE_SUB(NOW(), INTERVAL 7 DAY) THEN 1 ELSE 0 END) AS failed7dCount, "
                + "SUM(CASE WHEN " + IS_UNCONVERTIBLE_SQL + " THEN 1 ELSE 0 END) AS unconvertibleCount, "
                + "SUM(CASE WHEN " + IS_UNCONVERTIBLE_SQL
                + " AND " + REF_TIME_SQL + " >= DATE_SUB(NOW(), INTERVAL 24 HOUR) THEN 1 ELSE 0 END) AS unconvertible24hCount, "
                + "SUM(CASE WHEN NOT " + IS_UNCONVERTIBLE_SQL + " AND (" + IS_FAILED_SQL
                + " OR (" + IS_WAITING_SQL + " AND (" + STUCK_TIME_SQL + " OR IFNULL(att.normalized_retry_count, 0) >= 3))) "
                + " THEN 1 ELSE 0 END) AS recoverableCount "
                + CURRENT_MEDIA_SCOPE_SQL;
        List<Map<String, Object>> rows = queryList(sql);
        return rows.isEmpty() ? Collections.<String, Object>emptyMap() : rows.get(0);
    }

    private long countLegacyRecoverable()
    {
        String sql = "SELECT COUNT(1) FROM biz_student_answer "
                + "WHERE practical_version_id IS NULL "
                + "AND student_answer IS NOT NULL AND student_answer != '' "
                + "AND (LOWER(student_answer) LIKE '%.docx' OR LOWER(student_answer) LIKE '%.doc') "
                + "AND preview_path IS NULL "
                + "AND COALESCE(preview_error_message, '') NOT LIKE '%该文件无法转换为预览%' "
                + "AND COALESCE(preview_error_message, '') NOT LIKE '%作品页数必须在1至50页之间%' "
                + "AND COALESCE(preview_error_message, '') NOT LIKE '%加密 PDF 无法生成页图%' "
                + "AND (preview_status = 'failed' "
                + "  OR (preview_status IN ('pending', 'converting') "
                + "      AND COALESCE(preview_last_retry_time, submit_time) <= DATE_SUB(NOW(), INTERVAL " + STUCK_MINUTES + " MINUTE)))";
        return countBySql(sql);
    }

    private long countCountyRecoverable()
    {
        String sql = "SELECT COUNT(1) FROM biz_county_exam_answer "
                + "WHERE student_answer IS NOT NULL AND student_answer != '' "
                + "AND COALESCE(preview_error_message, '') NOT LIKE '%该文件无法转换为预览%' "
                + "AND COALESCE(preview_error_message, '') NOT LIKE '%作品页数必须在1至50页之间%' "
                + "AND COALESCE(preview_error_message, '') NOT LIKE '%加密 PDF 无法生成页图%' "
                + "AND COALESCE(normalized_error_message, '') NOT LIKE '%该文件无法转换为预览%' "
                + "AND COALESCE(normalized_error_message, '') NOT LIKE '%作品页数必须在1至50页之间%' "
                + "AND COALESCE(normalized_error_message, '') NOT LIKE '%加密 PDF 无法生成页图%' "
                + "AND (normalized_status = 'failed' "
                + "  OR (normalized_status IN ('pending', 'converting') "
                + "      AND COALESCE(normalized_last_retry_time, submit_time) <= DATE_SUB(NOW(), INTERVAL " + STUCK_MINUTES + " MINUTE)))";
        return countBySql(sql);
    }

    private List<Map<String, Object>> queryProblemClasses()
    {
        String abnormalFilter = "(" + IS_FAILED_SQL + " OR " + IS_UNCONVERTIBLE_SQL
                + " OR (" + IS_WAITING_SQL + " AND (" + STUCK_TIME_SQL + " OR IFNULL(att.normalized_retry_count, 0) >= 3)))";
        String sampleErrorExpr = "COALESCE("
                + "NULLIF(TRIM(att.preview_error_message), ''), "
                + "NULLIF(TRIM(att.normalized_error_message), ''), "
                + "CASE WHEN att.file_kind = 'OFFICE' AND att.preview_status IN ('pending', 'converting') THEN '预览排队/转换中超时卡死' "
                + "     WHEN att.normalized_status IN ('pending', 'converting') THEN '页图转换排队/转换中超时卡死' "
                + "     ELSE '转换失败' END)";
        String sql = "SELECT "
                + "COALESCE(d.dept_name, '未分配学校') AS deptName, "
                + "art.context_id AS lessonId, "
                + "COALESCE(l.lesson_title, CONCAT('课程#', art.context_id)) AS lessonTitle, "
                + "COALESCE(s.entry_year, '') AS entryYear, "
                + "COALESCE(s.class_code, '') AS classCode, "
                + "COUNT(1) AS totalAbnormal, "
                + "SUM(CASE WHEN NOT " + IS_UNCONVERTIBLE_SQL + " AND NOT " + IS_FAILED_SQL + " AND " + IS_WAITING_SQL + " THEN 1 ELSE 0 END) AS stuckCount, "
                + "SUM(CASE WHEN NOT " + IS_UNCONVERTIBLE_SQL + " AND IFNULL(att.normalized_retry_count, 0) >= 3 THEN 1 ELSE 0 END) AS exhaustedCount, "
                + "SUM(CASE WHEN NOT " + IS_UNCONVERTIBLE_SQL + " AND " + IS_FAILED_SQL + " THEN 1 ELSE 0 END) AS failedCount, "
                + "SUM(CASE WHEN " + IS_UNCONVERTIBLE_SQL + " THEN 1 ELSE 0 END) AS unconvertibleCount, "
                + "MAX(" + sampleErrorExpr + ") AS sampleError, "
                + "MAX(" + REF_TIME_SQL + ") AS latestTime "
                + "FROM biz_practical_attachment att "
                + "INNER JOIN biz_practical_submission_version v ON v.version_id = att.version_id "
                + "INNER JOIN biz_practical_artifact art ON art.artifact_id = v.artifact_id "
                + "LEFT JOIN biz_lesson l ON l.lesson_id = art.context_id "
                + "LEFT JOIN biz_student s ON s.student_id = art.student_id "
                + "LEFT JOIN sys_user u ON u.user_id = s.user_id "
                + "LEFT JOIN sys_dept d ON d.dept_id = COALESCE(u.dept_id, l.dept_id) "
                + "WHERE v.version_status = 'CURRENT' "
                + "AND att.file_kind IN ('OFFICE', 'PDF', 'IMAGE') "
                + "AND " + abnormalFilter + " "
                + "AND " + REF_TIME_SQL + " >= DATE_SUB(NOW(), INTERVAL 30 DAY) "
                + "GROUP BY COALESCE(d.dept_name, '未分配学校'), art.context_id, "
                + "         COALESCE(l.lesson_title, CONCAT('课程#', art.context_id)), "
                + "         COALESCE(s.entry_year, ''), COALESCE(s.class_code, '') "
                + "ORDER BY latestTime DESC, totalAbnormal DESC "
                + "LIMIT 20";
        return queryList(sql);
    }

    private List<Map<String, Object>> queryAttachmentErrorBreakdown()
    {
        String abnormalFilter = "(" + IS_FAILED_SQL + " OR " + IS_UNCONVERTIBLE_SQL
                + " OR (" + IS_WAITING_SQL + " AND (" + STUCK_TIME_SQL + " OR IFNULL(att.normalized_retry_count, 0) >= 3)))";
        String reasonExpr = "COALESCE("
                + "NULLIF(TRIM(att.preview_error_message), ''), "
                + "NULLIF(TRIM(att.normalized_error_message), ''), "
                + "CASE WHEN att.file_kind = 'OFFICE' AND att.preview_status IN ('pending', 'converting') THEN '预览排队/转换中超时卡死' "
                + "     WHEN att.normalized_status IN ('pending', 'converting') THEN '页图转换排队/转换中超时卡死' "
                + "     ELSE '未记录原因' END)";
        String sql = "SELECT "
                + reasonExpr + " AS errorMessage, "
                + "MAX(CASE WHEN " + IS_UNCONVERTIBLE_SQL + " THEN 1 ELSE 0 END) AS unconvertibleFlag, "
                + "COUNT(1) AS total, "
                + "MAX(" + REF_TIME_SQL + ") AS lastTime "
                + CURRENT_MEDIA_SCOPE_SQL
                + "AND " + abnormalFilter + " "
                + "AND " + REF_TIME_SQL + " >= DATE_SUB(NOW(), INTERVAL 7 DAY) "
                + "GROUP BY " + reasonExpr + " "
                + "ORDER BY total DESC "
                + "LIMIT 10";
        List<Map<String, Object>> rows = queryList(sql);
        List<Map<String, Object>> normalized = new ArrayList<>();
        for (Map<String, Object> row : rows)
        {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("errorMessage", row.get("errorMessage"));
            item.put("unconvertible", number(row.get("unconvertibleFlag")) > 0L);
            item.put("total", number(row.get("total")));
            item.put("lastTime", row.get("lastTime"));
            normalized.add(item);
        }
        return normalized;
    }

    private List<Map<String, Object>> queryRecoverableAttachmentRows(Integer recentHours)
    {
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT att.attachment_id AS attachmentId, ");
        sql.append("CASE WHEN ").append(IS_UNCONVERTIBLE_SQL).append(" THEN 1 ELSE 0 END AS isUnconv ");
        sql.append(CURRENT_MEDIA_SCOPE_SQL);
        sql.append("AND (").append(IS_FAILED_SQL)
                .append(" OR (").append(IS_WAITING_SQL)
                .append(" AND (").append(STUCK_TIME_SQL)
                .append(" OR IFNULL(att.normalized_retry_count, 0) >= 3))) ");
        if (recentHours != null && recentHours > 0)
        {
            int clampedHours = Math.min(recentHours, 24 * 365);
            sql.append("AND ").append(REF_TIME_SQL)
                    .append(" >= DATE_SUB(NOW(), INTERVAL ").append(clampedHours).append(" HOUR) ");
        }
        sql.append("ORDER BY att.attachment_id DESC LIMIT ").append(MAX_RECOVER_BATCH);
        return queryList(sql.toString());
    }

    private List<Map<String, Object>> queryList(String sql)
    {
        if (jdbcTemplate == null) return new ArrayList<>();
        try
        {
            return jdbcTemplate.queryForList(sql);
        }
        catch (Exception e)
        {
            log.warn("【转换诊断查询】执行失败: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    private long countBySql(String sql)
    {
        if (jdbcTemplate == null) return 0L;
        try
        {
            Long count = jdbcTemplate.queryForObject(sql, Long.class);
            return count == null ? 0L : count;
        }
        catch (Exception e)
        {
            log.warn("【转换诊断统计】执行失败: {}", e.getMessage());
            return 0L;
        }
    }

    private long number(Object value)
    {
        if (value instanceof Number) return ((Number) value).longValue();
        if (value == null) return 0L;
        try
        {
            return Long.parseLong(String.valueOf(value));
        }
        catch (Exception e)
        {
            return 0L;
        }
    }

    private int asInt(Object value)
    {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }
}
