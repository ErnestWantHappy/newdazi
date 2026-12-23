package com.ruoyi.business.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import com.ruoyi.business.config.ClassroomRoomKey;
import com.ruoyi.business.domain.PracticalAttachment;
import com.ruoyi.business.domain.vo.PracticalSubmissionVo;
import com.ruoyi.business.mapper.BizStudentAnswerMapper;
import com.ruoyi.business.mapper.ClassroomSecurityMapper;
import com.ruoyi.business.util.DatabaseErrorUtils;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;

/**
 * 相同作业文件提示。
 *
 * <p>只复用提交附件的 SHA-256 内容摘要，不自动认定抄袭或扣分；教师在班级范围内确认后静音该组。</p>
 */
@Service
public class PracticalDuplicateService
{
    @Autowired private BizStudentAnswerMapper studentAnswerMapper;
    @Autowired private PracticalArtifactService practicalArtifactService;
    @Autowired private ClassroomSecurityMapper securityMapper;
    @Autowired private GuideSheetAccessService access;

    public List<Map<String, Object>> list(Long lessonId, Long questionId, String entryYear, String classCode)
    {
        if (lessonId == null || questionId == null
                || StringUtils.isBlank(entryYear) || StringUtils.isBlank(classCode))
        {
            throw new ServiceException("课程、题目、年级和班级必须同时提供");
        }
        Long deptId = access.requireManageableLessonClassDept(lessonId, entryYear, classCode);
        return buildGroups(deptId, lessonId, questionId, entryYear, classCode);
    }

    private List<Map<String, Object>> buildGroups(Long deptId, Long lessonId, Long questionId,
                                                  String entryYear, String classCode)
    {
        String year = entryYear.trim();
        String normalizedClass = ClassroomRoomKey.normalizeClassCode(classCode);
        List<PracticalSubmissionVo> submissions = studentAnswerMapper.selectPracticalSubmissions(
                lessonId, questionId, normalizedClass, year, deptId);
        practicalArtifactService.enrichSubmissions(submissions, false);

        Map<String, Map<Long, Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (PracticalSubmissionVo submission : submissions)
        {
            if (submission == null || submission.getStudentId() == null || submission.getAttachments() == null)
            {
                continue;
            }
            for (PracticalAttachment attachment : submission.getAttachments())
            {
                if (attachment == null || StringUtils.isBlank(attachment.getSha256())) continue;
                String sha = attachment.getSha256().trim().toLowerCase(Locale.ROOT);
                Map<Long, Map<String, Object>> students = grouped.computeIfAbsent(sha, key -> new LinkedHashMap<>());
                if (students.containsKey(submission.getStudentId())) continue;
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("studentId", submission.getStudentId());
                row.put("studentName", submission.getStudentName());
                row.put("studentNo", submission.getStudentNo());
                row.put("answerId", submission.getAnswerId());
                row.put("submitTime", submission.getSubmitTime());
                row.put("attachmentId", attachment.getAttachmentId());
                row.put("fileName", attachment.getOriginalFileName());
                row.put("fileSize", attachment.getFileSize());
                students.put(submission.getStudentId(), row);
            }
        }

        List<String> acknowledgedRows = acknowledgedClassShas(
                deptId, year, normalizedClass, lessonId, questionId);
        Set<String> acknowledged = new HashSet<>(
                acknowledgedRows == null ? new ArrayList<>() : acknowledgedRows);
        List<Map<String, Object>> groups = new ArrayList<>();
        for (Map.Entry<String, Map<Long, Map<String, Object>>> entry : grouped.entrySet())
        {
            if (entry.getValue().size() < 2) continue;
            List<Map<String, Object>> students = new ArrayList<>(entry.getValue().values());
            Map<String, Object> first = students.get(0);
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("sha256", entry.getKey());
            group.put("fileName", first.get("fileName"));
            group.put("fileSize", first.get("fileSize"));
            group.put("studentCount", students.size());
            group.put("students", students);
            group.put("acknowledged", acknowledged.contains(entry.getKey()));
            groups.add(group);
        }
        groups.sort(Comparator
                .comparingInt((Map<String, Object> row) -> -((Number) row.get("studentCount")).intValue())
                .thenComparing(row -> String.valueOf(row.get("fileName"))));
        return groups;
    }

    public Map<String, Object> acknowledge(Long lessonId, Long questionId, String entryYear,
                                           String classCode, String sha256)
    {
        if (lessonId == null || questionId == null || StringUtils.isBlank(entryYear)
                || StringUtils.isBlank(classCode) || StringUtils.isBlank(sha256))
        {
            throw new ServiceException("课程、题目、班级和文件摘要必须同时提供");
        }
        String normalized = sha256.trim().toLowerCase(Locale.ROOT);
        if (!normalized.matches("[a-f0-9]{64}"))
        {
            throw new ServiceException("文件摘要无效");
        }
        Long deptId = access.requireManageableLessonClassDept(lessonId, entryYear, classCode);
        List<Map<String, Object>> groups = buildGroups(deptId, lessonId, questionId, entryYear, classCode);
        boolean exists = false;
        for (Map<String, Object> group : groups)
        {
            Object count = group.get("studentCount");
            if (normalized.equals(group.get("sha256")) && count instanceof Number
                    && ((Number) count).intValue() >= 2)
            {
                exists = true;
                break;
            }
        }
        if (!exists)
        {
            throw new ServiceException("当前没有该文件的重复组，请刷新后再标记已核实");
        }
        try
        {
            securityMapper.upsertDuplicateAck(deptId, entryYear.trim(),
                    ClassroomRoomKey.normalizeClassCode(classCode), lessonId, questionId,
                    normalized, SecurityUtils.getUserId());
        }
        catch (DataAccessException ex)
        {
            if (DatabaseErrorUtils.isMissingTable(ex))
            {
                throw new ServiceException("相同文件提醒数据表尚未迁移，请管理员先执行数据库迁移");
            }
            throw ex;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sha256", normalized);
        result.put("acknowledged", true);
        return result;
    }

    private List<String> acknowledgedClassShas(Long deptId, String entryYear, String classCode,
                                               Long lessonId, Long questionId)
    {
        try
        {
            return securityMapper.selectAcknowledgedDuplicateShas(deptId, entryYear, classCode, lessonId, questionId);
        }
        catch (DataAccessException ex)
        {
            if (!DatabaseErrorUtils.isMissingTable(ex))
            {
                throw ex;
            }
            return new ArrayList<>();
        }
    }
}
