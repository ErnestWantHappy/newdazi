package com.ruoyi.business.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.business.domain.BizScoringDetail;
import com.ruoyi.business.domain.BizStudentAnswer;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.domain.BizLessonAssignment;
import com.ruoyi.business.domain.PracticalArtifact;
import com.ruoyi.business.domain.PracticalAttachment;
import com.ruoyi.business.domain.PracticalQuestionMaterial;
import com.ruoyi.business.domain.PracticalSubmissionVersion;
import com.ruoyi.business.domain.PracticalRubricSnapshot;
import com.ruoyi.business.domain.dto.PracticalUploadTicket;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.business.domain.vo.PracticalArtifactVo;
import com.ruoyi.business.domain.vo.PracticalSubmissionVo;
import com.ruoyi.business.mapper.BizScoringDetailMapper;
import com.ruoyi.business.mapper.BizStudentAnswerMapper;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.PracticalArtifactMapper;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUploadUtils;

/**
 * 普通课程操作题逻辑作品、版本和附件闭环。
 */
@Service
public class PracticalArtifactService
{
    @Value("${ruoyi.migration.startup-recovery-enabled:true}")
    private boolean startupRecoveryEnabled = true;
    private static final long STUCK_NORMALIZATION_TIMEOUT_MILLIS = 10L * 60L * 1000L;
    private static final long AUTO_RETRY_INTERVAL_MILLIS = 60L * 60L * 1000L;
    private static final long RECOVER_STUCK_NORMALIZATION_TIMEOUT_MILLIS = 2L * 60L * 1000L;
    private static final int MAX_NORMALIZATION_RETRY_COUNT = 3;
    private static final int MAX_MISSING_PREVIEW_RECOVERY_COUNT = 200;
    private static final String CONTEXT_LESSON = "LESSON";
    private static final String TICKET_PREFIX = "student:practical-artifact-ticket:";

    @Autowired
    private RedisCache redisCache;

    @Autowired
    private PracticalFilePolicyService filePolicyService;

    @Autowired
    private PracticalArtifactMapper artifactMapper;

    @Autowired
    private BizStudentAnswerMapper studentAnswerMapper;

    @Autowired
    private BizStudentMapper studentMapper;

    @Autowired
    private BizLessonAssignmentMapper lessonAssignmentMapper;

    @Autowired
    private BizScoringDetailMapper scoringDetailMapper;

    @Autowired
    private PracticalAttachmentConversionService conversionService;

    @Autowired
    private PracticalRubricSnapshotService rubricSnapshotService;

    @Autowired(required = false)
    private LessonClassQuestionBindingService questionBindingService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired private ClassroomTaskStateService taskStateService;

    /**
     * 单文件暂存。多图作品由前端逐张上传，最终一次提交全部 token。
     */
    public PracticalUploadTicket stageStudentFile(Long studentId,
                                                  Long lessonId,
                                                  BizLessonQuestionDetailVo question,
                                                  MultipartFile file) throws Exception
    {
        requireFileQuestion(question);
        // 已评分文件也可暂存新作品；暂存不改动当前作品和成绩。
        return stageFile(studentId, lessonId, question, file, "student-answer-artifact/");
    }

    /** 仅由已校验班级和学生归属的教师代提交服务调用，保留可追溯的来源路径。 */
    public PracticalUploadTicket stageTeacherPaperFile(Long studentId, Long lessonId,
            BizLessonQuestionDetailVo question, MultipartFile file) throws Exception
    {
        return stageFile(studentId, lessonId, question, file, "student-answer-artifact/teacher-paper/");
    }

    private PracticalUploadTicket stageFile(Long studentId, Long lessonId,
            BizLessonQuestionDetailVo question, MultipartFile file, String folder) throws Exception
    {
        if (studentId == null || lessonId == null || question == null || question.getQuestionId() == null)
        {
            throw new ServiceException("操作题上传上下文不完整");
        }
        PracticalUploadTicket ticket = filePolicyService.inspect(
                file, question.getPracticalAllowedExtensions());

        String uploadDir = RuoYiConfig.getUploadPath()
                + "/" + folder + UUID.randomUUID().toString().replace("-", "");
        String resourcePath = FileUploadUtils.upload(
                uploadDir, file, new String[] { ticket.getFileExtension() }, true);
        String token = UUID.randomUUID().toString().replace("-", "");
        ticket.setToken(token);
        ticket.setStudentId(studentId);
        ticket.setLessonId(lessonId);
        ticket.setQuestionId(question.getQuestionId());
        ticket.setResourcePath(resourcePath);
        redisCache.setCacheObject(ticketKey(token), ticket, 60, TimeUnit.MINUTES);
        // 兼容尚未更新的学生端：旧提交接口仍可在一小时内认领该路径。
        redisCache.setCacheObject("student:practical-upload-owner:" + resourcePath,
                studentId, 60, TimeUnit.MINUTES);
        return ticket;
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public PracticalArtifactVo submitLessonArtifact(Long studentId,
                                                    Long submittedByUserId,
                                                    BizLessonQuestionDetailVo question,
                                                    Long lessonId,
                                                    Long expectedVersionId,
                                                    List<String> uploadTokens)
    {
        requireFileQuestion(question);
        BizStudent student = studentMapper.selectBizStudentByStudentId(studentId);
        if (student == null) throw new ServiceException("未找到学生信息");
        if (questionBindingService != null)
        {
            questionBindingService.lockClassForWrite(lessonId, student.getDeptId(),
                    student.getEntryYear(), student.getClassCode());
            question = requireCurrentBoundQuestion(
                    student, questionBindingService, lessonId, question.getQuestionId());
            requireFileQuestion(question);
        }
        // 与课程推进共用指派行锁，防止控制器校验后课程切换，旧课作品仍写入。
        BizLessonAssignment current = lessonAssignmentMapper.selectCurrentAssignmentForUpdate(
                student.getEntryYear(), student.getClassCode(), student.getDeptId());
        if (current == null || !lessonId.equals(current.getLessonId()))
            throw new ServiceException("该课程已结束，仅能提交当前课程的作业");
        return submitArtifact(studentId, submittedByUserId, question, lessonId,
                expectedVersionId, uploadTokens, false, false, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public PracticalArtifactVo submitTeacherPaperArtifact(Long studentId, Long submittedByUserId,
            BizLessonQuestionDetailVo question, Long lessonId, Long expectedVersionId,
            List<String> uploadTokens, boolean replace, Integer expectedScore)
    {
        BizStudent student = studentMapper.selectBizStudentByStudentId(studentId);
        if (student == null) throw new ServiceException("未找到学生信息");
        if (questionBindingService != null)
        {
            questionBindingService.lockClassForWrite(lessonId, student.getDeptId(),
                    student.getEntryYear(), student.getClassCode());
            question = requireCurrentBoundQuestion(
                    student, questionBindingService, lessonId, question.getQuestionId());
            requireFileQuestion(question);
        }
        return submitArtifact(studentId, submittedByUserId, question, lessonId,
                expectedVersionId, uploadTokens, true, replace, expectedScore);
    }

    private PracticalArtifactVo submitArtifact(Long studentId, Long submittedByUserId,
            BizLessonQuestionDetailVo question, Long lessonId, Long expectedVersionId,
            List<String> uploadTokens, boolean teacherPaper, boolean replace, Integer expectedScore)
    {
        List<PracticalUploadTicket> tickets = resolveTickets(
                studentId, lessonId, question, uploadTokens);
        validateLogicalWork(question, tickets);

        Date now = new Date();
        PracticalArtifact artifact = artifactMapper.selectByContextForUpdate(
                CONTEXT_LESSON, lessonId, studentId, question.getQuestionId());
        if (artifact == null)
        {
            if (expectedVersionId != null)
            {
                throw new ServiceException("作品版本已发生变化，请刷新后重新提交");
            }
            artifact = new PracticalArtifact();
            artifact.setContextType(CONTEXT_LESSON);
            artifact.setContextId(lessonId);
            artifact.setStudentId(studentId);
            artifact.setQuestionId(question.getQuestionId());
            artifact.setLatestVersionNo(0);
            artifact.setLockVersion(0);
            artifact.setCreateTime(now);
            artifact.setUpdateTime(now);
            artifactMapper.insertArtifact(artifact);
            artifact = artifactMapper.selectByContextForUpdate(
                    CONTEXT_LESSON, lessonId, studentId, question.getQuestionId());
        }
        if (!Objects.equals(expectedVersionId, artifact.getCurrentVersionId()))
        {
            throw new ServiceException("作品版本已发生变化，请刷新后重新提交");
        }

        BizStudentAnswer existingAnswer = studentAnswerMapper.selectLatestByStudentLessonQuestion(
                studentId, lessonId, question.getQuestionId());
        if (existingAnswer != null)
        {
            existingAnswer = studentAnswerMapper.selectByIdForUpdate(existingAnswer.getAnswerId());
        }
        // 学生可自主重交当前课文件，旧成绩在同一事务中随旧版本归档，失败由事务回滚。
        if (!teacherPaper && existingAnswer != null && existingAnswer.getScore() != null
                && artifact.getCurrentVersionId() == null)
        {
            throw new ServiceException("原作品版本信息缺失，请联系老师核对后再重交");
        }
        // 在版本锁和答案锁内再次核对，防止识别期间学生补交或另一位教师完成评分后被覆盖。
        if (teacherPaper && existingAnswer != null)
        {
            boolean hasWork = existingAnswer.getScore() != null
                    || (existingAnswer.getStudentAnswer() != null && !existingAnswer.getStudentAnswer().trim().isEmpty());
            if ((hasWork && !replace) || !Objects.equals(expectedScore, existingAnswer.getScore()))
                throw new ServiceException("作品或成绩已发生变化，请刷新后重新确认导入");
        }
        String scoringDetailsJson = serializeScoringDetails(existingAnswer);
        if (artifact.getCurrentVersionId() != null)
        {
            int superseded = artifactMapper.supersedeVersion(
                    artifact.getCurrentVersionId(),
                    existingAnswer == null ? null : existingAnswer.getScore(),
                    scoringDetailsJson,
                    now);
            if (superseded <= 0)
            {
                throw new ServiceException("作品版本已发生变化，请刷新后重新提交");
            }
        }

        int nextVersionNo = (artifact.getLatestVersionNo() == null ? 0 : artifact.getLatestVersionNo()) + 1;
        PracticalSubmissionVersion version = new PracticalSubmissionVersion();
        version.setArtifactId(artifact.getArtifactId());
        PracticalRubricSnapshot rubricSnapshot = rubricSnapshotService.ensureLatest(
                lessonId, question, submittedByUserId);
        version.setRubricSnapshotId(rubricSnapshot.getSnapshotId());
        version.setVersionNo(nextVersionNo);
        version.setVersionStatus("CURRENT");
        version.setScoreStatus("UNGRADED");
        version.setSubmittedByUserId(submittedByUserId);
        version.setSubmitTime(now);
        version.setCreateTime(now);
        artifactMapper.insertVersion(version);

        List<PracticalAttachment> attachments = new ArrayList<PracticalAttachment>();
        for (int index = 0; index < tickets.size(); index++)
        {
            PracticalUploadTicket ticket = tickets.get(index);
            PracticalAttachment attachment = toAttachment(ticket, version.getVersionId(), index, now);
            artifactMapper.insertAttachment(attachment);
            attachments.add(attachment);
        }

        PracticalAttachment primary = attachments.get(0);
        BizStudentAnswer answer = new BizStudentAnswer();
        answer.setStudentId(studentId);
        answer.setLessonId(lessonId);
        answer.setQuestionId(question.getQuestionId());
        answer.setStudentAnswer(primary.getResourcePath());
        answer.setIsCorrect(false);
        answer.setScore(null);
        answer.setAnswerTime(0);
        answer.setSubmitTime(now);
        answer.setPreviewStatus(primary.getPreviewStatus());
        answer.setPreviewPath(primary.getPreviewPath());
        answer.setPreviewRetryCount(0);
        answer.setPreviewErrorMessage(null);
        answer.setPracticalArtifactId(artifact.getArtifactId());
        answer.setPracticalVersionId(version.getVersionId());
        studentAnswerMapper.upsertAnswer(answer);
        artifactMapper.bindVersionAnswer(version.getVersionId(), answer.getAnswerId());

        if (artifactMapper.updateCurrentVersion(
                artifact.getArtifactId(), version.getVersionId(), nextVersionNo,
                artifact.getLockVersion(), now) <= 0)
        {
            throw new ServiceException("作品版本已发生变化，请刷新后重新提交");
        }
        if (existingAnswer != null)
        {
            scoringDetailMapper.deleteBizScoringDetailByAnswerId(existingAnswer.getAnswerId());
        }

        registerAfterCommit(tickets, attachments);
        if (!teacherPaper) {
            BizStudent student = studentMapper.selectBizStudentByStudentId(studentId);
            taskStateService.markInTransaction(student, student.getDeptId(), lessonId,
                    question.getQuestionId(), ClassroomTaskStateService.SUBMITTED);
        }
        return buildArtifactVo(artifact.getArtifactId(), version, attachments);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void deleteCurrentLessonArtifact(Long studentId,
                                            Long lessonId,
                                            Long questionId,
                                            Long expectedVersionId)
    {
        BizStudent student = studentMapper.selectBizStudentByStudentId(studentId);
        if (student == null) throw new ServiceException("未找到学生信息");
        if (questionBindingService != null)
        {
            questionBindingService.lockClassForWrite(lessonId, student.getDeptId(),
                    student.getEntryYear(), student.getClassCode());
            requireCurrentBoundQuestion(
                    student, questionBindingService, lessonId, questionId);
        }
        BizLessonAssignment current = lessonAssignmentMapper.selectCurrentAssignmentForUpdate(
                student.getEntryYear(), student.getClassCode(), student.getDeptId());
        if (current == null || !lessonId.equals(current.getLessonId()))
            throw new ServiceException("该课程已结束，仅能修改当前课程的作业");
        PracticalArtifact artifact = artifactMapper.selectByContextForUpdate(
                CONTEXT_LESSON, lessonId, studentId, questionId);
        if (artifact == null || artifact.getCurrentVersionId() == null)
        {
            return;
        }
        if (!Objects.equals(expectedVersionId, artifact.getCurrentVersionId()))
        {
            throw new ServiceException("作品版本已发生变化，请刷新后重新操作");
        }
        BizStudentAnswer answer = studentAnswerMapper.selectLatestByStudentLessonQuestion(
                studentId, lessonId, questionId);
        if (answer == null)
        {
            throw new ServiceException("作品答题记录不存在");
        }
        answer = studentAnswerMapper.selectByIdForUpdate(answer.getAnswerId());
        // 已退回有成绩的作品也应保留到新提交成功，不能通过删除提前撤销原成绩。
        PracticalSubmissionPolicy.assertCanUpdate(answer, false);
        Date now = new Date();
        artifactMapper.deleteCurrentVersion(
                artifact.getCurrentVersionId(), answer.getScore(), serializeScoringDetails(answer), now);
        scoringDetailMapper.deleteBizScoringDetailByAnswerId(answer.getAnswerId());
        studentAnswerMapper.clearPracticalAnswer(answer.getAnswerId(), artifact.getArtifactId());
        if (artifactMapper.updateCurrentVersion(
                artifact.getArtifactId(), null, artifact.getLatestVersionNo(),
                artifact.getLockVersion(), now) <= 0)
        {
            throw new ServiceException("作品版本已发生变化，请刷新后重新操作");
        }
        taskStateService.withdrawSubmissionInTransaction(student, lessonId, questionId);
    }

    private BizLessonQuestionDetailVo requireCurrentBoundQuestion(
            BizStudent student, LessonClassQuestionBindingService service,
            Long lessonId, Long questionId)
    {
        BizLessonQuestionDetailVo bound = service.findQuestion(
                lessonId, questionId, student.getDeptId(),
                student.getEntryYear(), student.getClassCode());
        if (bound == null)
        {
            throw new ServiceException("题目已不属于当前班级课程，请刷新页面后重试");
        }
        return bound;
    }

    public PracticalArtifactVo getCurrentLessonArtifact(Long studentId, Long lessonId, Long questionId)
    {
        PracticalArtifact artifact = artifactMapper.selectByContext(
                CONTEXT_LESSON, lessonId, studentId, questionId);
        if (artifact == null || artifact.getCurrentVersionId() == null)
        {
            return null;
        }
        PracticalSubmissionVersion version = artifactMapper.selectVersionById(artifact.getCurrentVersionId());
        if (version == null)
        {
            return null;
        }
        return buildArtifactVo(artifact.getArtifactId(), version,
                artifactMapper.selectAttachmentsByVersion(version.getVersionId()));
    }

    public void enrichSubmissions(List<PracticalSubmissionVo> submissions)
    {
        enrichSubmissions(submissions, true);
    }

    public void enrichSubmissions(List<PracticalSubmissionVo> submissions, boolean autoDispatchPending)
    {
        if (submissions == null) return;
        for (PracticalSubmissionVo submission : submissions)
        {
            if (submission != null && submission.getPracticalVersionId() != null)
            {
                PracticalSubmissionVersion version = artifactMapper.selectVersionById(
                        submission.getPracticalVersionId());
                if (version != null)
                {
                    submission.setVersionNo(version.getVersionNo());
                    submission.setRubricSnapshotId(version.getRubricSnapshotId());
                    PracticalRubricSnapshot rubric = rubricSnapshotService.resolve(
                            version.getVersionId(), null, null, null);
                    if (rubric != null)
                    {
                        submission.setMaxScore(rubric.getQuestionScore());
                        submission.setRubricSnapshotVersion(rubric.getSnapshotVersion());
                    }
                }
                submission.setAttachments(artifactMapper.selectAttachmentsByVersion(
                        submission.getPracticalVersionId()));
                hydrateNormalizedPages(submission.getAttachments());
                if (autoDispatchPending)
                {
                    for (PracticalAttachment attachment : submission.getAttachments())
                    {
                        if (attachment != null && "pending".equals(attachment.getNormalizedStatus()))
                        {
                            conversionService.convertAsync(attachment.getAttachmentId());
                        }
                    }
                }
            }
        }
    }

    /** 学生只能看到起始文件和补充资源，教师参考答案绝不下发。 */
    public List<PracticalQuestionMaterial> getStudentMaterials(Long questionId)
    {
        List<PracticalQuestionMaterial> result = new ArrayList<PracticalQuestionMaterial>();
        for (PracticalQuestionMaterial material : artifactMapper.selectMaterialsByQuestion(questionId))
        {
            if (material != null && !"REFERENCE".equals(material.getMaterialType()))
            {
                result.add(material);
            }
        }
        return result;
    }

    public int retryFailedAttachments(List<PracticalSubmissionVo> submissions)
    {
        Object triggered = retryFailedAttachmentsSummary(submissions).get("triggeredCount");
        return triggered instanceof Number ? ((Number) triggered).intValue() : 0;
    }

    /** 教师手动触发当前班级的失败/卡死附件重转并返回精确统计。 */
    public Map<String, Object> retryFailedAttachmentsSummary(List<PracticalSubmissionVo> submissions)
    {
        int matched = 0;
        int triggered = 0;
        int skipped = 0;
        int skippedUnconvertible = 0;
        if (submissions != null)
        {
            for (PracticalSubmissionVo submission : submissions)
            {
                if (submission == null || submission.getAttachments() == null) continue;
                for (PracticalAttachment attachment : submission.getAttachments())
                {
                    if (isUnconvertibleAttachment(attachment))
                    {
                        skippedUnconvertible++;
                        continue;
                    }
                    if (!isRecoverableNormalization(attachment))
                    {
                        continue;
                    }
                    matched++;
                    if (conversionService.retry(attachment.getAttachmentId(), true, false))
                    {
                        triggered++;
                    }
                    else
                    {
                        skipped++;
                    }
                }
            }
        }
        Map<String, Object> summary = new HashMap<String, Object>();
        summary.put("matchedCount", matched);
        summary.put("triggeredCount", triggered);
        summary.put("skippedCount", skipped);
        summary.put("skippedUnconvertibleCount", skippedUnconvertible);
        return summary;
    }

    /** 小时任务兜底捞回失败或卡住的多附件页图任务。 */
    public Map<String, Object> retryExpiredAttachments()
    {
        return retryRecoverableAttachments(AUTO_RETRY_INTERVAL_MILLIS,
                STUCK_NORMALIZATION_TIMEOUT_MILLIS);
    }

    /**
     * 旧版本命中页图缓存时会漏掉当前 Office 附件的 PDF 预览写入。
     * 启动后先对账已生成的 PDF，只有缺失 PDF 的附件才重新入队，避免状态误报和重复转换。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverOfficeAttachmentsMissingPreviewAfterStartup()
    {
        // 文件尚在同步时不能把历史预览重新入队或修改附件状态。
        if (!startupRecoveryEnabled) return;
        List<PracticalAttachment> attachments = artifactMapper.selectOfficeAttachmentsMissingPreview(
                MAX_MISSING_PREVIEW_RECOVERY_COUNT);
        int reconciledCount = 0;
        int triggeredCount = 0;
        Date now = new Date();
        for (PracticalAttachment attachment : attachments)
        {
            if (attachment == null || attachment.getAttachmentId() == null) continue;
            if (conversionService.reconcileExistingOfficePreview(attachment.getAttachmentId()))
            {
                reconciledCount++;
            }
            else if (artifactMapper.resetOfficeAttachmentMissingPreview(
                    attachment.getAttachmentId(), now) > 0
                    && conversionService.convertAsync(attachment.getAttachmentId()))
            {
                triggeredCount++;
            }
        }
        if (!attachments.isEmpty())
        {
            org.slf4j.LoggerFactory.getLogger(PracticalArtifactService.class).info(
                    "【逻辑作品预览恢复】检查 {} 条，已有 PDF 对账 {} 条，重新入队 {} 条",
                    attachments.size(), reconciledCount, triggeredCount);
        }
    }

    /** Office 进程池重建后立即捞回被中断的多附件任务。 */
    public Map<String, Object> retryAttachmentsAfterOfficeRecovered()
    {
        return retryRecoverableAttachments(0L,
                RECOVER_STUCK_NORMALIZATION_TIMEOUT_MILLIS);
    }

    private Map<String, Object> retryRecoverableAttachments(long failedIntervalMillis,
                                                            long stuckTimeoutMillis)
    {
        Date now = new Date();
        Date failedBefore = new Date(now.getTime() - failedIntervalMillis);
        Date stuckBefore = new Date(now.getTime() - stuckTimeoutMillis);
        List<PracticalAttachment> attachments = artifactMapper.selectRecoverableAttachments(
                failedBefore, stuckBefore, MAX_NORMALIZATION_RETRY_COUNT);
        int triggeredCount = 0;
        for (PracticalAttachment attachment : attachments)
        {
            if (attachment != null && attachment.getAttachmentId() != null
                    && conversionService.retry(attachment.getAttachmentId()))
            {
                triggeredCount++;
            }
        }
        Map<String, Object> result = new HashMap<String, Object>();
        result.put("matchedCount", attachments.size());
        result.put("triggeredCount", triggeredCount);
        result.put("skippedCount", Math.max(attachments.size() - triggeredCount, 0));
        return result;
    }

    /**
     * 教师手动重转准入判定：
     * 仅拦截真正“不可转换毒文件”与 10 分钟内仍在正常执行的任务；
     * 因系统故障烧满自动重试次数或卡死在 pending/converting 的有效作品必须允许教师一键救回。
     */
    private boolean isRecoverableNormalization(PracticalAttachment attachment)
    {
        if (attachment == null || attachment.getAttachmentId() == null
                || "unsupported".equals(attachment.getNormalizedStatus())
                || isUnconvertibleAttachment(attachment))
        {
            return false;
        }
        if ("failed".equals(attachment.getNormalizedStatus())) return true;
        if ("OFFICE".equals(attachment.getFileKind()) && "failed".equals(attachment.getPreviewStatus())) return true;
        long now = System.currentTimeMillis();
        if ("converting".equals(attachment.getNormalizedStatus())
                || "pending".equals(attachment.getNormalizedStatus()))
        {
            Date normRef = attachment.getNormalizedLastRetryTime();
            if (normRef == null) normRef = attachment.getUpdateTime();
            if (normRef == null) normRef = attachment.getCreateTime();
            if (normRef != null && now - normRef.getTime() >= STUCK_NORMALIZATION_TIMEOUT_MILLIS) return true;
        }
        if ("OFFICE".equals(attachment.getFileKind())
                && ("converting".equals(attachment.getPreviewStatus())
                || "pending".equals(attachment.getPreviewStatus())))
        {
            Date prevRef = attachment.getPreviewLastRetryTime();
            if (prevRef == null) prevRef = attachment.getUpdateTime();
            if (prevRef == null) prevRef = attachment.getCreateTime();
            if (prevRef != null && now - prevRef.getTime() >= STUCK_NORMALIZATION_TIMEOUT_MILLIS) return true;
        }
        return false;
    }

    private boolean isUnconvertibleAttachment(PracticalAttachment attachment)
    {
        if (attachment == null) return false;
        return com.ruoyi.business.utils.FileConversionUtils.isUnconvertibleMessage(attachment.getPreviewErrorMessage())
                || com.ruoyi.business.utils.FileConversionUtils.isUnconvertibleMessage(attachment.getNormalizedErrorMessage());
    }

    private List<PracticalUploadTicket> resolveTickets(Long studentId,
                                                       Long lessonId,
                                                       BizLessonQuestionDetailVo question,
                                                       List<String> uploadTokens)
    {
        if (uploadTokens == null || uploadTokens.isEmpty() || uploadTokens.size() > 10)
        {
            throw new ServiceException("请选择要提交的操作题作品");
        }
        Set<String> uniqueTokens = new HashSet<String>();
        List<PracticalUploadTicket> tickets = new ArrayList<PracticalUploadTicket>();
        for (String token : uploadTokens)
        {
            String normalized = token == null ? "" : token.trim();
            if (normalized.isEmpty() || !uniqueTokens.add(normalized))
            {
                throw new ServiceException("上传凭证为空或重复");
            }
            Object cached = redisCache.getCacheObject(ticketKey(normalized));
            if (!(cached instanceof PracticalUploadTicket))
            {
                throw new ServiceException("上传凭证已失效，请重新选择文件");
            }
            PracticalUploadTicket ticket = (PracticalUploadTicket) cached;
            if (!Objects.equals(studentId, ticket.getStudentId())
                    || !Objects.equals(lessonId, ticket.getLessonId())
                    || !Objects.equals(question.getQuestionId(), ticket.getQuestionId()))
            {
                throw new ServiceException("上传文件不属于当前学生或题目");
            }
            tickets.add(ticket);
        }
        return tickets;
    }

    private void validateLogicalWork(BizLessonQuestionDetailVo question,
                                     List<PracticalUploadTicket> tickets)
    {
        Set<String> allowed = filePolicyService.parseAllowedExtensions(
                question.getPracticalAllowedExtensions());
        boolean allImages = true;
        for (PracticalUploadTicket ticket : tickets)
        {
            if (!allowed.contains(ticket.getFileExtension()))
            {
                throw new ServiceException("当前操作题不允许提交该文件格式");
            }
            allImages = allImages && filePolicyService.isImage(ticket.getFileExtension());
        }
        if (!allImages && tickets.size() != 1)
        {
            throw new ServiceException("非图片作品只能提交一个文件，图片作品可提交多张");
        }
        int imageMaxCount = question.getPracticalImageMaxCount() == null
                ? 10 : question.getPracticalImageMaxCount();
        if (allImages && (tickets.size() < 1 || tickets.size() > Math.min(Math.max(imageMaxCount, 1), 10)))
        {
            throw new ServiceException("图片作品数量超出题目允许范围");
        }
    }

    private void requireFileQuestion(BizLessonQuestionDetailVo question) {
        if (question == null || (StringUtils.isNotBlank(question.getPracticalMode())
                && !"FILE".equalsIgnoreCase(question.getPracticalMode())))
            throw new ServiceException("请使用本题对应的作答入口，文件提交仅适用于文件操作题");
    }

    private PracticalAttachment toAttachment(PracticalUploadTicket ticket,
                                             Long versionId,
                                             int order,
                                             Date now)
    {
        PracticalAttachment attachment = new PracticalAttachment();
        attachment.setVersionId(versionId);
        attachment.setFileOrder(order);
        attachment.setFileKind(ticket.getFileKind());
        attachment.setOriginalFileName(ticket.getOriginalFileName());
        attachment.setResourcePath(ticket.getResourcePath());
        attachment.setFileExtension(ticket.getFileExtension());
        attachment.setMimeType(ticket.getMimeType());
        attachment.setFileSize(ticket.getFileSize());
        attachment.setSha256(ticket.getSha256());
        attachment.setSecurityStatus("VERIFIED");
        attachment.setPreviewRetryCount(0);
        attachment.setNormalizedStatus("pending");
        attachment.setNormalizedRetryCount(0);
        attachment.setCreateTime(now);
        attachment.setUpdateTime(now);
        if ("TEXT".equals(ticket.getFileKind()) || "HTML".equals(ticket.getFileKind()) || "ARCHIVE".equals(ticket.getFileKind())) {
            attachment.setNormalizedStatus("unsupported");
            attachment.setPreviewStatus("ARCHIVE".equals(ticket.getFileKind()) ? "unsupported" : "success");
            return attachment;
        }
        if ("IMAGE".equals(ticket.getFileKind()) || "PDF".equals(ticket.getFileKind()))
        {
            attachment.setPreviewStatus("success");
            attachment.setPreviewPath(ticket.getResourcePath());
        }
        else
        {
            attachment.setPreviewStatus("pending");
            attachment.setPreviewPath(null);
        }
        return attachment;
    }

    private String serializeScoringDetails(BizStudentAnswer answer)
    {
        if (answer == null || answer.getAnswerId() == null)
        {
            return "[]";
        }
        List<BizScoringDetail> details = scoringDetailMapper.selectDetailsByAnswerId(answer.getAnswerId());
        try
        {
            return objectMapper.writeValueAsString(details == null
                    ? Collections.emptyList() : details);
        }
        catch (Exception e)
        {
            throw new ServiceException("旧分项成绩快照失败，请稍后重试");
        }
    }

    private PracticalArtifactVo buildArtifactVo(Long artifactId,
                                                PracticalSubmissionVersion version,
                                                List<PracticalAttachment> attachments)
    {
        PracticalArtifactVo result = new PracticalArtifactVo();
        result.setArtifactId(artifactId);
        result.setVersionId(version.getVersionId());
        result.setVersionNo(version.getVersionNo());
        result.setVersionStatus(version.getVersionStatus());
        result.setScoreSnapshot(version.getScoreSnapshot());
        result.setSubmitTime(version.getSubmitTime());
        result.setAttachments(attachments == null
                ? new ArrayList<PracticalAttachment>() : attachments);
        hydrateNormalizedPages(result.getAttachments());
        return result;
    }

    private void hydrateNormalizedPages(List<PracticalAttachment> attachments)
    {
        if (attachments == null) return;
        for (PracticalAttachment attachment : attachments)
        {
            if (attachment == null || attachment.getNormalizedPagesJson() == null) continue;
            try
            {
                attachment.setNormalizedPages(objectMapper.readValue(
                        attachment.getNormalizedPagesJson(),
                        objectMapper.getTypeFactory().constructCollectionType(List.class, String.class)));
            }
            catch (Exception e)
            {
                attachment.setNormalizedPages(Collections.<String>emptyList());
            }
        }
    }

    private void registerAfterCommit(List<PracticalUploadTicket> tickets,
                                     List<PracticalAttachment> attachments)
    {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization()
        {
            @Override
            public void afterCommit()
            {
                for (PracticalUploadTicket ticket : tickets)
                {
                    redisCache.deleteObject(ticketKey(ticket.getToken()));
                }
                for (PracticalAttachment attachment : attachments)
                {
                    if ("pending".equals(attachment.getNormalizedStatus())) {
                        try {
                            conversionService.convertAsync(attachment.getAttachmentId());
                        } catch (RuntimeException e) {
                            // 事务已提交，转换故障不能再向学生报告提交失败。
                            org.slf4j.LoggerFactory.getLogger(PracticalArtifactService.class).warn("提交后附件转换投递失败，attachmentId={}", attachment.getAttachmentId(), e);
                        }
                    }
                }
            }
        });
    }

    private String ticketKey(String token)
    {
        return TICKET_PREFIX + token;
    }
}
