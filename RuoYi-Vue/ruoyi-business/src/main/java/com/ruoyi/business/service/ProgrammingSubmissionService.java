package com.ruoyi.business.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import com.ruoyi.business.domain.BizLesson;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.domain.BizLessonAssignment;
import com.ruoyi.business.domain.BizStudentAnswer;
import com.ruoyi.business.domain.ProgrammingDraft;
import com.ruoyi.business.domain.ProgrammingQuestionConfig;
import com.ruoyi.business.domain.ProgrammingSubmission;
import com.ruoyi.business.domain.ProgrammingSubmissionCase;
import com.ruoyi.business.domain.ProgrammingTestCase;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.business.domain.vo.StudentProgrammingPublicCaseVo;
import com.ruoyi.business.domain.vo.StudentProgrammingSubmissionCaseVo;
import com.ruoyi.business.domain.vo.StudentProgrammingSubmissionVo;
import com.ruoyi.business.judge.Judge0Client;
import com.ruoyi.business.judge.Judge0Properties;
import com.ruoyi.business.judge.Judge0Request;
import com.ruoyi.business.judge.Judge0Result;
import com.ruoyi.business.judge.Judge0StatusMapper;
import com.ruoyi.business.judge.JudgeOutcome;
import com.ruoyi.business.judge.JudgeOutput;
import com.ruoyi.business.judge.JudgeSourceWrapper;
import com.ruoyi.business.judge.OutputComparator;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.BizLessonMapper;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.BizStudentAnswerMapper;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.mapper.ProgrammingJudgeMapper;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.constant.HttpStatus;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;

@Service
public class ProgrammingSubmissionService {
    private static final String STATUS_WAITING = "WAITING";
    private static final String STATUS_JUDGING = "JUDGING";
    private static final String STATUS_SERVICE_ERROR = "SERVICE_ERROR";
    private static final String STATUS_CANCELLED = "CANCELLED";
    private static final String STATUS_COMPLETED = "COMPLETED";
    private static final Long CUSTOM_CASE_ID = 0L;
    /**
     * 服务端同步运行的学生锁有效期：必须覆盖单个测试点的最坏轮询耗时
     * （默认 24 次 × 500ms = 12 秒，服务器把间隔调大后接近 108 秒），
     * 原来的 10 秒/60 秒会在判题途中过期，让学生重复占用班级额度。
     */
    private static final long RUN_LOCK_SECONDS = 120L;
    /** 班级运行计数比学生锁多留一档余量，避免锁还在、计数先过期导致并发被低估。 */
    private static final long RUN_CLASS_TTL_SECONDS = 180L;
    /** 提交槽位键是归还班级桶的唯一线索，必须活到判题结束，不能沿用原来的 180 秒。 */
    private static final int SUBMISSION_SLOT_TTL_SECONDS = 6 * 60 * 60;
    @Autowired private ProgrammingJudgeMapper programmingMapper;
    @Autowired private BizQuestionMapper questionMapper;
    @Autowired private BizLessonQuestionMapper lessonQuestionMapper;
    @Autowired private BizLessonAssignmentMapper lessonAssignmentMapper;
    @Autowired private BizLessonMapper lessonMapper;
    @Autowired private BizStudentAnswerMapper studentAnswerMapper;
    @Autowired private BizStudentMapper studentMapper;
    @Autowired private RedisCache redisCache;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private Judge0Properties properties;
    @Autowired @Qualifier("judge0HttpClient") private Judge0Client httpClient;
    @Autowired @Qualifier("judge0MockClient") private Judge0Client mockClient;
    @Autowired(required = false) private PythonPracticeService pythonPracticeService;
    @Autowired(required = false) private LessonClassQuestionBindingService questionBindingService;

    public ProgrammingQuestionConfig getTeacherConfig(Long questionId, Long currentUserId, boolean admin) {
        assertQuestionOwner(requirePythonQuestion(questionId), currentUserId, admin);
        return programmingMapper.selectConfig(questionId);
    }
    public List<ProgrammingTestCase> getTeacherTestCases(Long questionId, Long currentUserId, boolean admin) {
        assertQuestionOwner(requirePythonQuestion(questionId), currentUserId, admin);
        return programmingMapper.selectTestCases(questionId);
    }

    /**
     * 题库选择器允许教师预览公开题，但不能因此泄露隐藏测试点。
     * 完整配置编辑仍严格限定为创建者或管理员。
     */
    public ProgrammingQuestionConfig getTeacherPreviewConfig(Long questionId, Long currentUserId, boolean admin) {
        assertQuestionPreviewAccess(requirePythonQuestion(questionId), currentUserId, admin);
        return programmingMapper.selectConfig(questionId);
    }

    public List<ProgrammingTestCase> getTeacherPreviewCases(Long questionId, Long currentUserId, boolean admin) {
        assertQuestionPreviewAccess(requirePythonQuestion(questionId), currentUserId, admin);
        return programmingMapper.selectPublicTestCases(questionId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveTeacherConfig(Long questionId, ProgrammingQuestionConfig config, Long currentUserId, boolean admin, String username) {
        BizQuestion question = requirePythonQuestion(questionId);
        assertQuestionOwner(question, currentUserId, admin);
        if (config == null) throw new ServiceException("编程题配置不能为空");
        ProgrammingQuestionConfig stored = programmingMapper.selectConfig(questionId);
        // 稳定外部题号只允许受控系统题导入写入，教师请求既不能抢占也不能清空已有编号。
        config.setExternalId(stored == null ? null : stored.getExternalId());
        config.setQuestionId(questionId); normalizeConfig(config); validateTestCases(config.getTestCases());
        // 题面、用例或资源限制一旦保存，旧验证结论立即失效，不能由客户端伪造 VALID。
        config.setValidationStatus("DRAFT"); config.setValidatedAt(null); config.setValidatedBy(null);
        config.setCreateBy(username); config.setUpdateBy(username); programmingMapper.upsertConfig(config);
        programmingMapper.deleteTestCases(questionId);
        int order = 1;
        for (ProgrammingTestCase testCase : config.getTestCases()) { testCase.setQuestionId(questionId); testCase.setOrderNum(order++); testCase.setCreateBy(username); testCase.setUpdateBy(username); programmingMapper.insertTestCase(testCase); }
        // 题库中修改了 Python 标题、说明或测试点后，自动同步到已包含该题的所有题单快照。
        if (pythonPracticeService != null) {
            pythonPracticeService.syncQuestionSnapshots(questionId);
        }
    }

    /** 教师参考代码必须在真实判题链路通过全部测试点，验证状态才可变为 VALID。 */
    public Map<String, Object> validateTeacherQuestion(Long questionId, Long currentUserId, boolean admin, String username) {
        BizQuestion question = requirePythonQuestion(questionId);
        assertQuestionOwner(question, currentUserId, admin);
        ProgrammingQuestionConfig config = programmingMapper.selectConfig(questionId);
        List<ProgrammingTestCase> cases = programmingMapper.selectTestCases(questionId);
        if (config == null) throw new ServiceException("请先保存 Python 判题配置");
        validateSource(question.getAnswer());
        validateTestCases(cases);
        programmingMapper.updateValidationStatus(questionId, "VALIDATING", username);
        List<Map<String, Object>> details = new ArrayList<Map<String, Object>>();
        boolean valid = true;
        try {
            for (ProgrammingTestCase testCase : cases) {
                Judge0Result judgeResult = execute(question.getAnswer(), testCase, config);
                String status = mapStatus(judgeResult, testCase.getExpectedOutput());
                Map<String, Object> detail = new HashMap<String, Object>();
                detail.put("caseName", testCase.getCaseName()); detail.put("isPublic", testCase.getIsPublic()); detail.put("statusCode", status);
                detail.put("timeSeconds", judgeResult == null ? null : judgeResult.getTimeSeconds()); detail.put("memoryKb", judgeResult == null ? null : judgeResult.getMemoryKb());
                // 教师看不到差异就只能反复试。这里把输入、期望、实际和原因一并返回，前端直接展开给老师看。
                detail.put("inputText", testCase.getInputText());
                detail.put("expectedOutput", testCase.getExpectedOutput());
                detail.put("actualOutput", judgeResult == null ? null : JudgeOutput.of(judgeResult.getStdout()).visible());
                // 教师最需要看到的是“提示语 → 输入 → 输出”的真实终端顺序。
                // 只给 visible() 会把提示语和结果粘成“请输入您的年龄免票”，和本机运行对不上。
                detail.put("terminalOutput", judgeResult == null ? null
                        : JudgeOutput.of(judgeResult.getStdout()).terminalText(testCase.getInputText()));
                if (!"ACCEPTED".equals(status)) {
                    detail.put("errorSummary", judgeResult == null ? null : trim(firstNonEmpty(judgeResult.getCompileOutput(), judgeResult.getStderr(), judgeResult.getMessage()), 1000));
                    detail.put("hint", JudgeOutcome.differenceHint(testCase.getExpectedOutput(),
                            judgeResult == null ? null : judgeResult.getStdout()));
                }
                details.add(detail);
                if (!"ACCEPTED".equals(status)) valid = false;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            programmingMapper.updateValidationStatus(questionId, "INVALID", username);
            throw new ServiceException("题目验证被中断，请稍后重试");
        } catch (RuntimeException ex) {
            programmingMapper.updateValidationStatus(questionId, "INVALID", username);
            throw ex;
        }
        programmingMapper.updateValidationStatus(questionId, valid ? "VALID" : "INVALID", username);
        if (valid && pythonPracticeService != null) {
            pythonPracticeService.syncQuestionSnapshots(questionId);
        }
        Map<String, Object> result = new HashMap<String, Object>();
        result.put("valid", valid); result.put("validationStatus", valid ? "VALID" : "INVALID"); result.put("passedCount", countAccepted(details)); result.put("totalCount", details.size()); result.put("cases", details);
        return result;
    }

    /**
     * 用教师参考代码跑出每个测试点的真实输出，供“一键生成期望输出”。
     * 不写库：教师看到结果后自行保存，避免静默覆盖已人工核对的答案。
     */
    public Map<String, Object> generateExpectedOutputs(Long questionId, Long currentUserId, boolean admin) {
        BizQuestion question = requirePythonQuestion(questionId);
        assertQuestionOwner(question, currentUserId, admin);
        ProgrammingQuestionConfig config = programmingMapper.selectConfig(questionId);
        if (config == null) throw new ServiceException("请先保存 Python 判题配置");
        validateSource(question.getAnswer());
        List<ProgrammingTestCase> cases = programmingMapper.selectTestCases(questionId);
        validateTestCases(cases);
        List<Map<String, Object>> outputs = new ArrayList<Map<String, Object>>();
        try {
            for (ProgrammingTestCase testCase : cases) {
                Judge0Result result = execute(question.getAnswer(), testCase, config);
                Map<String, Object> item = new HashMap<String, Object>();
                item.put("testCaseId", testCase.getTestCaseId());
                item.put("caseName", testCase.getCaseName());
                item.put("inputText", testCase.getInputText());
                item.put("expectedOutput", JudgeOutput.of(result == null ? null : result.getStdout()).plain());
                boolean needInput = JudgeOutput.needsMoreInput(result == null ? null : result.getStderr());
                // 参考代码还停在 input() 等输入，输出不完整，不能当成期望输出。
                item.put("statusCode", needInput ? "RUNTIME_ERROR" : Judge0StatusMapper.toPlatformStatus(result));
                item.put("errorSummary", needInput ? "参考代码还在等待输入：该测试点给的输入行数不够，请补足输入后再生成"
                        : (result == null ? null : trim(firstNonEmpty(result.getCompileOutput(), JudgeOutput.cleanError(result.getStderr()), result.getMessage()), 1000)));
                outputs.add(item);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ServiceException("生成期望输出被中断，请稍后重试");
        }
        Map<String, Object> data = new HashMap<String, Object>();
        data.put("cases", outputs);
        return data;
    }

    private static int countAccepted(List<Map<String, Object>> details) {
        int count = 0;
        for (Map<String, Object> detail : details) if ("ACCEPTED".equals(detail.get("statusCode"))) count++;
        return count;
    }

    /** Excel 预检复用正式 Judge0 链路，但不写题库和验证状态。 */
    public Map<String, Object> validateImportCandidate(String referenceCode, ProgrammingQuestionConfig config,
                                                        List<ProgrammingTestCase> cases) {
        validateSource(referenceCode); normalizeConfig(config); validateTestCases(cases);
        List<Map<String, Object>> details = new ArrayList<Map<String, Object>>();
        boolean valid = true;
        try {
            for (ProgrammingTestCase testCase : cases) {
                Judge0Result judgeResult = execute(referenceCode, testCase, config);
                String status = mapStatus(judgeResult, testCase.getExpectedOutput());
                Map<String, Object> detail = new HashMap<String, Object>(); detail.put("caseName", testCase.getCaseName()); detail.put("statusCode", status);
                if (!"ACCEPTED".equals(status)) {
                    // 导入预检属于教师自己的题目数据，失败时返回对比信息，便于定位编码或样例错误。
                    detail.put("judge0StatusId", judgeResult == null ? null : judgeResult.getStatusId());
                    detail.put("expectedOutput", testCase.getExpectedOutput());
                    detail.put("actualOutput", judgeResult == null ? null : judgeResult.getStdout());
                    detail.put("errorSummary", judgeResult == null ? null : firstNonEmpty(judgeResult.getCompileOutput(), judgeResult.getStderr(), judgeResult.getMessage()));
                }
                details.add(detail);
                if (!"ACCEPTED".equals(status)) valid = false;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ServiceException("导入预检被中断，请稍后重试");
        }
        Map<String, Object> result = new HashMap<String, Object>(); result.put("valid", valid); result.put("passedCount", countAccepted(details)); result.put("totalCount", details.size()); result.put("cases", details); return result;
    }

    public ProgrammingDraft getDraft(BizStudent student, Long deptId, Long lessonId, Long questionId) {
        assertStudentQuestionAccess(student, deptId, lessonId, questionId);
        return programmingMapper.selectDraft(student.getStudentId(), lessonId, questionId);
    }

    /** 返回给学生的配置只包含题目说明和资源限制，测试点单独按公开范围脱敏。 */
    public ProgrammingQuestionConfig getStudentConfig(BizStudent student, Long deptId, Long lessonId, Long questionId) {
        assertStudentQuestionAccess(student, deptId, lessonId, questionId);
        ProgrammingQuestionConfig stored = programmingMapper.selectConfig(questionId);
        if (stored == null || !"1".equals(stored.getEnabled())) throw new ServiceException("该编程题暂未开放");
        ProgrammingQuestionConfig safe = new ProgrammingQuestionConfig(); safe.setQuestionId(stored.getQuestionId()); safe.setLanguageCode("python"); safe.setTitle(stored.getTitle()); safe.setKnowledgePoints(stored.getKnowledgePoints()); safe.setNoInput(stored.getNoInput()); safe.setStarterCode(stored.getStarterCode()); safe.setInputDescription(stored.getInputDescription()); safe.setOutputDescription(stored.getOutputDescription()); safe.setSampleExplanation(stored.getSampleExplanation()); safe.setConstraintsText(stored.getConstraintsText()); safe.setNotesText(stored.getNotesText()); safe.setTimeLimitSeconds(stored.getTimeLimitSeconds()); safe.setMemoryLimitKb(stored.getMemoryLimitKb()); safe.setMaxOutputKb(stored.getMaxOutputKb());
        return safe;
    }

    public List<StudentProgrammingPublicCaseVo> getStudentPublicCases(BizStudent student, Long deptId, Long lessonId, Long questionId) {
        assertStudentQuestionAccess(student, deptId, lessonId, questionId);
        List<StudentProgrammingPublicCaseVo> result = new ArrayList<StudentProgrammingPublicCaseVo>();
        for (ProgrammingTestCase testCase : programmingMapper.selectPublicTestCases(questionId)) {
            StudentProgrammingPublicCaseVo item = new StudentProgrammingPublicCaseVo();
            item.setTestCaseId(testCase.getTestCaseId()); item.setCaseName(testCase.getCaseName()); item.setInputText(testCase.getInputText()); item.setExpectedOutput(testCase.getExpectedOutput()); result.add(item);
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveDraft(BizStudent student, Long deptId, Long lessonId, Long questionId, String sourceCode) {
        assertStudentQuestionAccess(student, deptId, lessonId, questionId); validateSource(sourceCode);
        if (questionBindingService != null) {
            questionBindingService.lockClassForWrite(
                    lessonId, deptId, student.getEntryYear(), student.getClassCode());
            assertLockedCurrentPythonQuestion(student, deptId, lessonId, questionId);
        }
        ProgrammingDraft draft = new ProgrammingDraft(); draft.setStudentId(student.getStudentId()); draft.setLessonId(lessonId); draft.setQuestionId(questionId); draft.setSourceCode(sourceCode); programmingMapper.upsertDraft(draft);
    }

    public ProgrammingSubmission submit(BizStudent student, Long deptId, Long lessonId, Long questionId, String sourceCode, String customInput, String submissionKey, String kind, String requestIp, ProgrammingSubmissionWorker worker) {
        assertStudentQuestionAccess(student, deptId, lessonId, questionId); validateSource(sourceCode);
        if (!"RUN".equals(kind) && !"CUSTOM_RUN".equals(kind) && !"SUBMIT".equals(kind)) throw new ServiceException("不支持的编程操作");
        if ("CUSTOM_RUN".equals(kind)) validateCustomInput(customInput);
        if (submissionKey == null || !submissionKey.matches("[A-Za-z0-9_-]{8,64}")) throw new ServiceException("提交幂等键格式错误");
        ProgrammingSubmission existing = programmingMapper.selectSubmissionByKey(student.getStudentId(), lessonId, questionId, submissionKey);
        if (existing != null) return existing;
        String rateKey;
        try {
            rateKey = reserveRateAndSlot(student, deptId, lessonId, questionId);
        } catch (ServiceException e) {
            // 同一幂等键并发重试时，返回已落库的原提交而不是误报学生锁占用。
            existing = programmingMapper.selectSubmissionByKey(student.getStudentId(), lessonId, questionId, submissionKey);
            if (existing != null) return existing;
            throw e;
        }
        try {
            existing = programmingMapper.selectSubmissionByKey(student.getStudentId(), lessonId, questionId, submissionKey);
            if (existing != null) { releaseReservation(student, lessonId, questionId, rateKey); return existing; }
            ProgrammingSubmission submission = new ProgrammingSubmission(); submission.setSubmissionKey(submissionKey); submission.setStudentId(student.getStudentId()); submission.setLessonId(lessonId); submission.setQuestionId(questionId); submission.setSourceCode(sourceCode); submission.setCustomInput("CUSTOM_RUN".equals(kind) ? (customInput == null ? "" : customInput) : null); submission.setSubmissionKind(kind); submission.setStatusCode(STATUS_WAITING); submission.setStatusMessage("等待判题"); submission.setRequestIp(requestIp); submission.setSubmittedAt(new Date());
            final ProgrammingSubmission candidate = submission;
            ProgrammingSubmission persisted = candidate;
            if (questionBindingService != null && transactionTemplate != null) {
                persisted = transactionTemplate.execute(status -> {
                    questionBindingService.lockClassForWrite(
                            lessonId, deptId, student.getEntryYear(), student.getClassCode());
                    ProgrammingSubmission duplicate = programmingMapper.selectSubmissionByKey(
                            student.getStudentId(), lessonId, questionId, submissionKey);
                    if (duplicate != null) return duplicate;
                    assertLockedCurrentPythonQuestion(student, deptId, lessonId, questionId);
                    programmingMapper.insertSubmission(candidate);
                    return candidate;
                });
                if (persisted != candidate) {
                    releaseReservation(student, lessonId, questionId, rateKey);
                    return persisted;
                }
            } else {
                programmingMapper.insertSubmission(candidate);
            }
            ProgrammingSubmission effective = persisted;
            try {
                // 槽位键记下提交当时的班级桶，判题结束归还时不再依赖可能已变更的学生档案。
                // 放进入队异常保护内：Redis 写失败也必须走服务失败收尾，不能留下永久 WAITING。
                redisCache.setCacheObject(slotKey(effective.getSubmissionId()), classSlotKey(student, lessonId, questionId), SUBMISSION_SLOT_TTL_SECONDS, TimeUnit.SECONDS);
                worker.judge(effective.getSubmissionId());
            } catch (RuntimeException e) {
                completeServiceFailure(effective, "判题任务无法进入队列：" + safeMessage(e));
                releaseSlot(effective.getSubmissionId(), student, lessonId, questionId);
                // 判题没有真正开始，不能占用学生每分钟额度。
                redisCache.decrementCounterOrDelete(rateKey);
            }
            return effective;
        } catch (DuplicateKeyException e) {
            releaseReservation(student, lessonId, questionId, rateKey);
            existing = programmingMapper.selectSubmissionByKey(student.getStudentId(), lessonId, questionId, submissionKey);
            if (existing != null) return existing;
            throw e;
        } catch (RuntimeException e) { releaseReservation(student, lessonId, questionId, rateKey); throw e; }
    }

    public List<StudentProgrammingSubmissionVo> getStudentHistory(BizStudent student, Long deptId, Long lessonId, Long questionId) {
        assertStudentQuestionAccess(student, deptId, lessonId, questionId);
        List<ProgrammingSubmission> list = programmingMapper.selectStudentSubmissions(student.getStudentId(), lessonId, questionId, 30);
        List<ProgrammingTestCase> publicCases = programmingMapper.selectPublicTestCases(questionId);
        Map<Long, ProgrammingTestCase> casesById = new HashMap<Long, ProgrammingTestCase>();
        for (ProgrammingTestCase item : publicCases) casesById.put(item.getTestCaseId(), item);
        List<StudentProgrammingSubmissionVo> result = new ArrayList<StudentProgrammingSubmissionVo>();
        for (ProgrammingSubmission item : list) {
            StudentProgrammingSubmissionVo safe = new StudentProgrammingSubmissionVo();
            safe.setSubmissionId(item.getSubmissionId()); safe.setSourceCode(item.getSourceCode()); safe.setSubmissionKind(item.getSubmissionKind()); safe.setStatusCode(item.getStatusCode()); safe.setStatusMessage(item.getStatusMessage()); safe.setScore(item.getScore()); safe.setPassedCaseCount(item.getPassedCaseCount()); safe.setTotalCaseCount(item.getTotalCaseCount()); safe.setTimeSeconds(item.getTimeSeconds()); safe.setMemoryKb(item.getMemoryKb()); safe.setSubmittedAt(item.getSubmittedAt()); safe.setJudgedAt(item.getJudgedAt()); safe.setCancelledAt(item.getCancelledAt());
            List<StudentProgrammingSubmissionCaseVo> safeCases = new ArrayList<StudentProgrammingSubmissionCaseVo>();
            for (ProgrammingSubmissionCase row : programmingMapper.selectSubmissionCases(item.getSubmissionId(), true)) {
                ProgrammingTestCase testCase = casesById.get(row.getTestCaseId());
                boolean customCase = "CUSTOM_RUN".equals(item.getSubmissionKind()) && CUSTOM_CASE_ID.equals(row.getTestCaseId());
                StudentProgrammingSubmissionCaseVo safeCase = new StudentProgrammingSubmissionCaseVo(); safeCase.setTestCaseId(row.getTestCaseId()); safeCase.setCaseName(customCase ? "自定义输入" : (testCase == null ? null : testCase.getCaseName())); safeCase.setInputText(customCase ? item.getCustomInput() : (testCase == null ? null : testCase.getInputText())); safeCase.setExpectedOutput(customCase ? null : (testCase == null ? null : testCase.getExpectedOutput())); safeCase.setActualOutput(row.getOutputText()); safeCase.setStatusCode(row.getStatusCode()); safeCase.setTimeSeconds(row.getTimeSeconds()); safeCase.setMemoryKb(row.getMemoryKb()); safeCase.setErrorMessage(row.getErrorSummary()); safeCases.add(safeCase);
            }
            safe.setCases(safeCases); result.add(safe);
        }
        return result;
    }

    /**
     * 旧版浏览器不能在本机运行 Python 时的兜底：服务端执行一次公开测试点，同步返回结果。
     * 不写提交、草稿、成绩和历史记录，避免“运行”污染正式数据；因此也不返回隐藏测试点。
     */
    public Map<String, Object> runPublicCases(BizStudent student, Long deptId, Long lessonId, Long questionId, String sourceCode) {
        return runPublicCases(student, deptId, lessonId, questionId, sourceCode, null);
    }

    public Map<String, Object> runPublicCases(BizStudent student, Long deptId, Long lessonId, Long questionId, String sourceCode, String stdin) {
        assertStudentQuestionAccess(student, deptId, lessonId, questionId);
        validateSource(sourceCode);
        ProgrammingQuestionConfig config = programmingMapper.selectConfig(questionId);
        if (config == null || !"1".equals(config.getEnabled())) throw new ServiceException("该编程题暂未开放");
        // 传了 stdin 说明是交互式运行：按用户逐步填写的输入跑一次，而不是按示例批量跑。
        if (stdin != null) return runInteractivePublic(student, config, sourceCode, stdin);
        List<ProgrammingTestCase> cases = programmingMapper.selectPublicTestCases(questionId);
        if (cases == null || cases.isEmpty()) throw new ServiceException("题目尚未配置可执行的示例测试点");
        Judge0Client client = resolveClient();
        String runToken = reserveRunConcurrency(student);
        List<Map<String, Object>> results = new ArrayList<Map<String, Object>>();
        try {
            for (ProgrammingTestCase testCase : cases) {
                renewRunConcurrency(student, runToken);
                Judge0Result result = executeWith(client, sourceCode, testCase, config);
                Map<String, Object> item = new HashMap<String, Object>();
                item.put("caseName", testCase.getCaseName()); item.put("inputText", testCase.getInputText()); item.put("expectedOutput", testCase.getExpectedOutput());
                // 按终端顺序回放，学生降级运行时看到的提示语、输入与输出顺序和本机一致。
                item.put("actualOutput", result == null ? null : JudgeOutput.of(result.getStdout()).terminalText(testCase.getInputText()));
                item.put("errorMessage", result == null ? null : trim(firstNonEmpty(result.getCompileOutput(), result.getStderr(), result.getMessage()), 1000));
                item.put("statusCode", mapStatus(result, testCase.getExpectedOutput()));
                item.put("timeSeconds", result == null ? null : result.getTimeSeconds()); item.put("memoryKb", result == null ? null : result.getMemoryKb());
                results.add(item);
                // 外部判题服务不可用时不再排队等待剩余测试点，直接让页面提示稍后重试。
                if ("SERVICE_ERROR".equals(item.get("statusCode"))) break;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ServiceException("运行被中断，请稍后重试");
        } finally { releaseRunConcurrency(student, runToken); }
        Map<String, Object> data = new HashMap<String, Object>(); data.put("mode", "SERVER"); data.put("cases", results);
        return data;
    }

    /**
     * 旧浏览器没有本机解释器时的交互式运行：用教师配置的资源限制，把当前累计输入交给程序。
     * 程序还差输入就返回 needInput，前端继续显示输入框；不写提交、草稿和成绩。
     */
    private Map<String, Object> runInteractivePublic(BizStudent student, ProgrammingQuestionConfig config,
                                                     String sourceCode, String stdin) {
        validateCustomInput(stdin);
        // 与示例运行共用同一把学生锁和同一个班级桶，学生不能靠切换运行方式绕过串行约束。
        String runToken = reserveRunConcurrency(student);
        try {
            ProgrammingTestCase customCase = new ProgrammingTestCase();
            customCase.setTestCaseId(CUSTOM_CASE_ID);
            customCase.setCaseName("自定义输入");
            customCase.setInputText(stdin);
            customCase.setIsPublic("1");
            customCase.setScoreWeight(0D);
            Judge0Result result = executeWith(resolveClient(), sourceCode, customCase, config);
            boolean needInput = JudgeOutput.needsMoreInput(result == null ? null : result.getStderr());
            boolean success = needInput || (result != null && Judge0StatusMapper.toPlatformStatus(result).equals("ACCEPTED"));
            String output = result == null ? "" : JudgeOutput.of(result.getStdout()).terminalText(stdin)
                    + JudgeOutput.cleanError(result.getStderr())
                    + (result.getCompileOutput() == null ? "" : result.getCompileOutput());
            Map<String, Object> data = new HashMap<String, Object>();
            data.put("mode", "SERVER");
            data.put("success", success);
            data.put("needInput", needInput);
            data.put("output", clip(output, 32768));
            data.put("statusCode", result == null ? "SERVICE_ERROR" : Judge0StatusMapper.toPlatformStatus(result));
            return data;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ServiceException("运行被中断，请稍后重试");
        } finally { releaseRunConcurrency(student, runToken); }
    }

    /**
     * 交互运行和示例运行共用同一把学生锁：两者都是同一名学生在同一题上连续点击，
     * 分成两把锁会让学生同时跑两条判题链，绕过“上一次运行还没结束”的串行约束，
     * 而班级桶只有一个，被绕过的并发最终全部压到判题机上。
     *
     * 锁值写本次请求的随机令牌，释放和续期都认主，避免锁超时后误删/误延长下一次运行的新锁。
     * 返回令牌交给调用方，在 finally 里原样归还。
     */
    private String reserveRunConcurrency(BizStudent student) {
        String studentKey = runStudentKey(student);
        String token = java.util.UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redisCache.setCacheObjectIfAbsent(studentKey, token, RUN_LOCK_SECONDS, TimeUnit.SECONDS)))
            throw new ServiceException("上一次运行还没结束，请稍候再试");
        String classKey = classRunKey(student);
        long active = redisCache.incrementCounterWithTtl(classKey, RUN_CLASS_TTL_SECONDS, TimeUnit.SECONDS);
        if (active > Math.max(1, properties.getClassConcurrency())) {
            redisCache.decrementCounterOrDelete(classKey);
            redisCache.deleteObjectIfValueMatches(studentKey, token);
            throw new ServiceException("本班同时运行的人数较多，请稍后再试");
        }
        return token;
    }

    /**
     * 一次运行可能串行跑多个测试点，总耗时远超单个锁 TTL；每跑一个测试点前续期一次。
     * 这样既保证整段运行独占学生锁，又让线程异常退出后锁最多在一个 TTL 内自动恢复，
     * 不必把 TTL 直接放大到“测试点数 × 单点最坏耗时”而让学生被锁死几分钟。
     */
    private void renewRunConcurrency(BizStudent student, String token) {
        redisCache.expireIfValueMatches(runStudentKey(student), token, RUN_LOCK_SECONDS, TimeUnit.SECONDS);
        // 班级计数只延长有效期，不涉及归属：即使已被同班其他请求重建，续期也是安全的。
        redisCache.expire(classRunKey(student), RUN_CLASS_TTL_SECONDS, TimeUnit.SECONDS);
    }

    private void releaseRunConcurrency(BizStudent student, String token) {
        redisCache.deleteObjectIfValueMatches(runStudentKey(student), token);
        // 班级槽位是本次请求自己加的，无论学生锁是否已过期都必须归还，否则额度只减不增。
        redisCache.decrementCounterOrDelete(classRunKey(student));
    }
    private String runStudentKey(BizStudent s) { return "judge0:run:student:" + s.getStudentId(); }
    private String classRunKey(BizStudent s) { return "judge0:run:class:" + s.getDeptId() + ":" + s.getEntryYear() + ":" + s.getClassCode(); }

    public void cancel(BizStudent student, Long deptId, Long lessonId, Long questionId, Long submissionId) {        assertStudentQuestionAccess(student, deptId, lessonId, questionId);
        int changed = programmingMapper.cancelSubmission(submissionId, student.getStudentId(), new Date());
        if (changed == 0) throw new ServiceException("仅等待中的本人提交可以取消");
        releaseSlot(submissionId, student, lessonId, questionId);
    }

    /** 进程异常重启后，旧队列不能继续占用学生锁，也不能被误判为零分。 */
    public void markStuckSubmissionAsServiceFailure(Long submissionId) {
        ProgrammingSubmission submission = programmingMapper.selectSubmissionById(submissionId);
        if (submission == null || (!STATUS_WAITING.equals(submission.getStatusCode()) && !STATUS_JUDGING.equals(submission.getStatusCode()))) return;
        completeServiceFailure(submission, "判题进程重启后未恢复，代码和提交已保留");
        releaseSlot(submission.getSubmissionId(), submission.getStudentId(), submission.getLessonId(), submission.getQuestionId());
    }

    /** 由独立线程调用；任何异常都记录为服务异常，绝不以零分代替。 */
    public void judgeSubmission(Long submissionId) {
        ProgrammingSubmission submission = programmingMapper.selectSubmissionById(submissionId);
        if (submission == null || programmingMapper.markJudging(submissionId, new Date()) != 1) return;
        try {
            ProgrammingQuestionConfig config = programmingMapper.selectConfig(submission.getQuestionId());
            if (config == null || !"1".equals(config.getEnabled())) throw new ServiceException("该编程题暂未开放判题");
            if ("CUSTOM_RUN".equals(submission.getSubmissionKind())) {
                ProgrammingTestCase customCase = new ProgrammingTestCase(); customCase.setTestCaseId(CUSTOM_CASE_ID); customCase.setCaseName("自定义输入"); customCase.setInputText(submission.getCustomInput()); customCase.setIsPublic("1"); customCase.setScoreWeight(0D); customCase.setOrderNum(1);
                Judge0Result customResult = execute(submission.getSourceCode(), customCase, config);
                ProgrammingSubmissionCase caseResult = toCustomCaseResult(submission.getSubmissionId(), customCase, customResult);
                programmingMapper.insertSubmissionCase(caseResult);
                complete(submission, config, java.util.Collections.singletonList(customCase), java.util.Collections.singletonList(caseResult), caseResult.getStatusCode());
                return;
            }
            List<ProgrammingTestCase> cases = "RUN".equals(submission.getSubmissionKind()) ? programmingMapper.selectPublicTestCases(submission.getQuestionId()) : programmingMapper.selectTestCases(submission.getQuestionId());
            if (cases == null || cases.isEmpty()) throw new ServiceException("题目尚未配置可执行测试点");
            List<ProgrammingSubmissionCase> results = new ArrayList<ProgrammingSubmissionCase>();
            boolean serviceFailure = false;
            for (ProgrammingTestCase testCase : cases) {
                Judge0Result result = execute(submission.getSourceCode(), testCase, config);
                ProgrammingSubmissionCase caseResult = toCaseResult(submission.getSubmissionId(), testCase, result);
                programmingMapper.insertSubmissionCase(caseResult); results.add(caseResult);
                if (STATUS_SERVICE_ERROR.equals(caseResult.getStatusCode())) { serviceFailure = true; break; }
            }
            complete(submission, config, cases, results, serviceFailure ? STATUS_SERVICE_ERROR : null);
        } catch (Exception e) {
            completeServiceFailure(submission, safeMessage(e));
        } finally { releaseSlot(submission.getSubmissionId(), submission.getStudentId(), submission.getLessonId(), submission.getQuestionId()); }
    }

    private Judge0Result execute(String sourceCode, ProgrammingTestCase testCase, ProgrammingQuestionConfig config) throws InterruptedException {
        return executeWith(resolveClient(), sourceCode, testCase, config);
    }

    private Judge0Result executeWith(Judge0Client client, String sourceCode, ProgrammingTestCase testCase, ProgrammingQuestionConfig config) throws InterruptedException {
        // 套壳后 input() 提示语带标记，判题才能既不误判也不误删学生输出。
        Judge0Request request = new Judge0Request(); request.setSourceCode(JudgeSourceWrapper.wrap(sourceCode)); request.setStdin(testCase.getInputText()); request.setExpectedOutput(JudgeSourceWrapper.needsWrap(sourceCode) ? null : testCase.getExpectedOutput()); request.setCpuTimeLimit(config.getTimeLimitSeconds()); request.setMemoryLimitKb(config.getMemoryLimitKb()); request.setMaxProcesses(config.getMaxProcesses()); request.setMaxFileSizeKb(config.getMaxFileSizeKb()); request.setMaxOutputKb(config.getMaxOutputKb());
        Judge0Result result = client.submit(request);
        if (result == null || result.getToken() == null) throw new ServiceException("Judge0 未返回提交令牌");
        for (int i = 0; i < Math.max(1, properties.getMaxPolls()); i++) { Thread.sleep(Math.max(100, properties.getPollIntervalMs())); result = client.poll(result.getToken()); if (result != null && result.isFinished()) return result; }
        throw new ServiceException("Judge0 判题轮询超时");
    }

    private Judge0Client resolveClient() {
        if ("mock".equalsIgnoreCase(properties.getMode())) return mockClient;
        if ("http".equalsIgnoreCase(properties.getMode())) return httpClient;
        throw new ServiceException("Judge0 判题服务未启用");
    }

    private ProgrammingSubmissionCase toCaseResult(Long submissionId, ProgrammingTestCase testCase, Judge0Result result) {
        ProgrammingSubmissionCase row = new ProgrammingSubmissionCase(); row.setSubmissionId(submissionId); row.setTestCaseId(testCase.getTestCaseId()); row.setIsPublic(testCase.getIsPublic()); row.setJudge0StatusId(result == null ? null : result.getStatusId()); row.setStatusCode(mapStatus(result, testCase.getExpectedOutput()));
        if (result != null) {
            row.setTimeSeconds(result.getTimeSeconds());
            row.setMemoryKb(result.getMemoryKb());
            if ("1".equals(testCase.getIsPublic())) {
                // 只有公开样例回写输出；这里同样回放成终端文本，学生看到的与教师端一致。
                row.setOutputText(clip(JudgeOutput.of(result.getStdout()).terminalText(testCase.getInputText()), 65536));
                row.setErrorSummary(trim(firstNonEmpty(result.getCompileOutput(), result.getStderr(), result.getMessage()), 1000));
            }
        }
        return row;
    }

    /** 自定义运行没有期望输出：执行成功即为“运行完成”，绝不参与答案比较或课程计分。 */
    private ProgrammingSubmissionCase toCustomCaseResult(Long submissionId, ProgrammingTestCase testCase, Judge0Result result) {
        ProgrammingSubmissionCase row = new ProgrammingSubmissionCase(); row.setSubmissionId(submissionId); row.setTestCaseId(CUSTOM_CASE_ID); row.setIsPublic("1"); row.setJudge0StatusId(result == null ? null : result.getStatusId());
        String status = JudgeOutcome.runStatus(result); row.setStatusCode(status);
        if (result != null) {
            row.setTimeSeconds(result.getTimeSeconds()); row.setMemoryKb(result.getMemoryKb());
            // 回放成终端文本：提示语、老师填的输入、程序输出按真实顺序排列。
            row.setOutputText(clip(JudgeOutput.of(result.getStdout()).terminalText(testCase.getInputText()), 65536));
            row.setErrorSummary(trim(firstNonEmpty(result.getCompileOutput(), result.getStderr(), result.getMessage()), 1000));
        }
        return row;
    }

    private void complete(final ProgrammingSubmission submission, final ProgrammingQuestionConfig config, final List<ProgrammingTestCase> testCases, final List<ProgrammingSubmissionCase> results, final String forcedStatus) {
        transactionTemplate.execute(status -> { completeInTransaction(submission, config, testCases, results, forcedStatus); return null; });
    }

    private void completeInTransaction(ProgrammingSubmission submission, ProgrammingQuestionConfig config, List<ProgrammingTestCase> testCases, List<ProgrammingSubmissionCase> results, String forcedStatus) {
        ProgrammingSubmission finalRow = programmingMapper.selectSubmissionById(submission.getSubmissionId());
        if (finalRow == null || STATUS_CANCELLED.equals(finalRow.getStatusCode())) return;
        // 判题是异步线程回写：提交时已做当前课校验，但推进可能发生在判题完成前。
        // 这里按事务内加锁的当前指派再核一次，旧课只保留判题记录，不回写答案。
        boolean canWriteAnswer = false;
        BizStudent answerStudent = studentMapper.selectBizStudentByStudentId(finalRow.getStudentId());
        if (answerStudent != null) {
            if (questionBindingService != null) {
                questionBindingService.lockClassForWrite(finalRow.getLessonId(),
                        answerStudent.getDeptId(), answerStudent.getEntryYear(), answerStudent.getClassCode());
            }
            BizLessonAssignment currentAssignment = lessonAssignmentMapper.selectCurrentAssignmentForUpdate(
                    answerStudent.getEntryYear(), answerStudent.getClassCode(), answerStudent.getDeptId());
            canWriteAnswer = currentAssignment != null && finalRow.getLessonId().equals(currentAssignment.getLessonId());
            if (canWriteAnswer && questionBindingService != null) {
                BizLessonQuestionDetailVo bound = questionBindingService.findQuestion(
                        finalRow.getLessonId(), finalRow.getQuestionId(), answerStudent.getDeptId(),
                        answerStudent.getEntryYear(), answerStudent.getClassCode());
                canWriteAnswer = isPythonPractical(bound);
            }
        }
        int passed = 0; double totalWeight = 0D; double passedWeight = 0D; double maxTime = 0D; int maxMemory = 0;
        Map<Long, ProgrammingTestCase> casesById = new HashMap<Long, ProgrammingTestCase>();
        for (ProgrammingTestCase testCase : testCases) { casesById.put(testCase.getTestCaseId(), testCase); totalWeight += testCase.getScoreWeight() == null ? 1D : testCase.getScoreWeight(); }
        for (ProgrammingSubmissionCase result : results) {
            ProgrammingTestCase testCase = casesById.get(result.getTestCaseId());
            if (testCase == null) continue;
            double weight = testCase.getScoreWeight() == null ? 1D : testCase.getScoreWeight();
            if ("ACCEPTED".equals(result.getStatusCode())) { passed++; passedWeight += weight; }
            if (result.getTimeSeconds() != null) maxTime = Math.max(maxTime, result.getTimeSeconds());
            if (result.getMemoryKb() != null) maxMemory = Math.max(maxMemory, result.getMemoryKb());
        }
        String status = forcedStatus == null ? summarize(results, passed) : forcedStatus;
        finalRow.setStatusCode(status); finalRow.setStatusMessage(statusMessage(status)); finalRow.setPassedCaseCount(passed); finalRow.setTotalCaseCount(testCases.size()); finalRow.setTimeSeconds(maxTime); finalRow.setMemoryKb(maxMemory); finalRow.setJudgedAt(new Date());
        if ("SUBMIT".equals(finalRow.getSubmissionKind()) && !STATUS_SERVICE_ERROR.equals(status)) {
            int questionScore = lessonQuestionScore(
                    finalRow.getStudentId(), finalRow.getLessonId(), finalRow.getQuestionId());
            finalRow.setScore(JudgeOutcome.weightedScore(questionScore, passedWeight, totalWeight));
        }
        if (programmingMapper.updateSubmissionResult(finalRow) != 1) return;
        // 推进只阻止旧课成绩回写，判题记录本身仍须结束，避免学生一直看到“判题中”。
        if (canWriteAnswer && "SUBMIT".equals(finalRow.getSubmissionKind()) && !STATUS_SERVICE_ERROR.equals(status)) writeExistingAnswer(finalRow, finalRow.getScore(), "ACCEPTED".equals(status));
    }

    private void completeServiceFailure(ProgrammingSubmission submission, String message) {
        ProgrammingSubmission row = programmingMapper.selectSubmissionById(submission.getSubmissionId()); if (row == null || STATUS_CANCELLED.equals(row.getStatusCode())) return;
        row.setStatusCode(STATUS_SERVICE_ERROR); row.setStatusMessage("判题服务异常，代码和提交已保留"); row.setErrorSummary(message); row.setPassedCaseCount(0); row.setTotalCaseCount(0); row.setJudgedAt(new Date()); programmingMapper.updateSubmissionResult(row);
        // 提交接口会读取入参状态决定是否标记课堂任务已提交，内存对象必须同步失败状态。
        submission.setStatusCode(STATUS_SERVICE_ERROR); submission.setStatusMessage("判题服务异常，代码和提交已保留");
    }

    // 系统判题分只作参考；答题行同步代码，正式分数必须等教师确认。
    private void writeExistingAnswer(ProgrammingSubmission submission, int score, boolean correct) {
        BizStudentAnswer answer = new BizStudentAnswer(); answer.setStudentId(submission.getStudentId()); answer.setLessonId(submission.getLessonId()); answer.setQuestionId(submission.getQuestionId()); answer.setStudentAnswer(submission.getSourceCode()); answer.setSubmitTime(new Date()); answer.setAnswerTime(submission.getTimeSeconds() == null ? 0 : (int) Math.ceil(submission.getTimeSeconds())); studentAnswerMapper.upsertProgrammingAnswer(answer);
    }

    private void assertStudentQuestionAccess(BizStudent student, Long deptId, Long lessonId, Long questionId) {
        if (student == null || lessonId == null || questionId == null) throw new ServiceException("课程或题目参数不完整");
        Long current = lessonAssignmentMapper.selectCurrentLessonByClass(student.getEntryYear(), student.getClassCode(), deptId);
        if (!lessonId.equals(current)) throw forbidden("只能操作当前指派课程的编程题");
        // 这里只做准入校验，不加行锁：本方法的调用方都没有事务，FOR UPDATE 出了语句就释放，
        // 既锁不住任何东西，又让人误以为当前课已经互斥。真正的当前课互斥在 completeInTransaction
        // 写成绩前用 selectCurrentAssignmentForUpdate 取锁，那里才有事务边界。
        BizLessonAssignment assignment = lessonAssignmentMapper.selectCurrentAssignment(
                student.getEntryYear(), student.getClassCode(), deptId);
        if (assignment == null || !Integer.valueOf(1).equals(assignment.getPracticalOpen()))
            throw forbidden("本课操作题暂未开放");
        BizLesson lesson = lessonMapper.selectBizLessonByLessonId(lessonId);
        if (lesson == null) throw new ServiceException("课程不存在");
        if (lesson.getDeptId() == null || !deptId.equals(lesson.getDeptId())) throw forbidden("无权访问该课程");
        List<BizLessonQuestionDetailVo> questions = questionBindingService == null
                ? lessonQuestionMapper.selectDetailsByLessonId(lessonId)
                : questionBindingService.selectQuestionsForClass(
                        lessonId, deptId, student.getEntryYear(), student.getClassCode());
        for (BizLessonQuestionDetailVo q : questions) if (questionId.equals(q.getQuestionId()) && isPythonPractical(q)) return;
        throw new ServiceException("题目不存在或不是 Python 编程题");
    }

    /** 调用前必须已按课程行→当前指派行的顺序加锁。 */
    private void assertLockedCurrentPythonQuestion(BizStudent student, Long deptId,
                                                    Long lessonId, Long questionId) {
        String entryYear = student.getEntryYear() == null ? null : student.getEntryYear().trim();
        String classCode = com.ruoyi.business.config.ClassroomRoomKey.normalizeClassCode(
                student.getClassCode());
        BizLessonAssignment currentAssignment = lessonAssignmentMapper.selectCurrentAssignmentForUpdate(
                entryYear, classCode, deptId);
        if (currentAssignment == null || !lessonId.equals(currentAssignment.getLessonId())
                || !Integer.valueOf(1).equals(currentAssignment.getPracticalOpen()))
        {
            throw forbidden("当前课程已切换或操作题暂未开放，请刷新页面后重试");
        }
        BizLessonQuestionDetailVo bound = questionBindingService.findQuestion(
                lessonId, questionId, deptId, entryYear, classCode);
        if (!isPythonPractical(bound))
        {
            throw new ServiceException("题目已不属于当前班级课程，请刷新页面后重试");
        }
    }

    private BizQuestion requirePythonQuestion(Long questionId) { BizQuestion question = questionMapper.selectBizQuestionByQuestionId(questionId); if (!isPythonPractical(question)) throw new ServiceException("题目不存在或不是 Python 在线编程操作题"); return question; }
    private boolean isPythonPractical(BizQuestion question) { return question != null && "practical".equalsIgnoreCase(question.getQuestionType()) && "PYTHON".equalsIgnoreCase(question.getPracticalMode()); }
    private boolean isPythonPractical(BizLessonQuestionDetailVo question) { return question != null && "practical".equalsIgnoreCase(question.getQuestionType()) && "PYTHON".equalsIgnoreCase(question.getPracticalMode()); }
    private void assertQuestionOwner(BizQuestion question, Long currentUserId, boolean admin) { if (!admin && (currentUserId == null || !currentUserId.equals(question.getCreatorId()))) throw forbidden("无权访问他人创建的 Python 题配置"); }
    private void assertQuestionPreviewAccess(BizQuestion question, Long currentUserId, boolean admin) {
        if (admin || (currentUserId != null && currentUserId.equals(question.getCreatorId())) || "Y".equalsIgnoreCase(question.getIsPublic()) || "1".equals(question.getIsPublic())) return;
        throw forbidden("无权预览他人创建的私有 Python 题");
    }
    private static ServiceException forbidden(String message) { return new ServiceException(message, HttpStatus.FORBIDDEN); }
    private void validateSource(String sourceCode) { if (sourceCode == null || sourceCode.trim().isEmpty()) throw new ServiceException("代码不能为空"); if (sourceCode.getBytes(StandardCharsets.UTF_8).length > Math.max(1024, properties.getMaxSourceBytes())) throw new ServiceException("代码超过允许大小"); }
    private void validateCustomInput(String customInput) { if (customInput != null && customInput.getBytes(StandardCharsets.UTF_8).length > 65536) throw new ServiceException("自定义输入不能超过 64KB"); }
    private void normalizeConfig(ProgrammingQuestionConfig c) { if (c.getTitle() == null || c.getTitle().trim().isEmpty()) throw new ServiceException("题目标题不能为空"); validateTextLength("题目标题", c.getTitle(), 255); validateTextLength("知识点", c.getKnowledgePoints(), 500); c.setNoInput("1".equals(c.getNoInput()) ? "1" : "0"); if (c.getContentVersion() == null || c.getContentVersion() < 1) c.setContentVersion(1); if (c.getTimeLimitSeconds() == null || c.getTimeLimitSeconds() < 0.1D || c.getTimeLimitSeconds() > 10D) throw new ServiceException("时限应在 0.1 至 10 秒之间"); if (c.getMemoryLimitKb() == null || c.getMemoryLimitKb() < 16384 || c.getMemoryLimitKb() > 524288) throw new ServiceException("内存应在 16MB 至 512MB 之间"); if (c.getMaxProcesses() == null || c.getMaxProcesses() < 1 || c.getMaxProcesses() > 8) throw new ServiceException("进程数应在 1 至 8 之间"); if (c.getMaxFileSizeKb() == null || c.getMaxFileSizeKb() < 1 || c.getMaxFileSizeKb() > 4096) throw new ServiceException("文件限制应在 1KB 至 4MB 之间"); if (c.getMaxOutputKb() == null || c.getMaxOutputKb() < 1 || c.getMaxOutputKb() > 1024) throw new ServiceException("输出限制应在 1KB 至 1MB 之间"); validateTextLength("输入说明", c.getInputDescription(), 20000); validateTextLength("输出说明", c.getOutputDescription(), 20000); validateTextLength("样例解释", c.getSampleExplanation(), 20000); validateTextLength("限制条件", c.getConstraintsText(), 20000); validateTextLength("注意事项", c.getNotesText(), 20000); validateTextLength("初始代码", c.getStarterCode(), Math.max(1024, properties.getMaxSourceBytes())); }
    private void validateTestCases(List<ProgrammingTestCase> cases) {
        if (cases == null || cases.isEmpty()) throw new ServiceException("至少配置一个测试点");
        if (cases.size() > 50) throw new ServiceException("测试点数量不能超过 50 个");
        boolean publicCase = false;
        boolean hiddenCase = false;
        double totalWeight = 0D;
        for (ProgrammingTestCase c : cases) {
            validateTextLength("测试点名称", c.getCaseName(), 128);
            validateTextLength("测试点输入", c.getInputText(), 65536);
            validateTextLength("测试点期望输出", c.getExpectedOutput(), 65536);
            if (c.getExpectedOutput() == null || c.getExpectedOutput().trim().isEmpty()) throw new ServiceException("测试点期望输出不能为空");
            if ("1".equals(c.getIsPublic())) publicCase = true;
            else { c.setIsPublic("0"); hiddenCase = true; }
            if (c.getScoreWeight() == null || c.getScoreWeight() <= 0D) throw new ServiceException("测试点权重必须大于零");
            totalWeight += c.getScoreWeight();
        }
        if (!publicCase) throw new ServiceException("至少需要一个公开样例");
        if (!hiddenCase) throw new ServiceException("至少需要一个隐藏测试点");
        if (Math.abs(totalWeight - 100D) > 0.000001D) {
            throw new ServiceException("测试点权重合计必须为 100，当前为 " + formatWeight(totalWeight));
        }
    }

    private String formatWeight(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.000001D) return String.valueOf((long) Math.rint(value));
        return String.valueOf(Math.round(value * 100D) / 100D);
    }
    private void validateTextLength(String label, String value, int maxBytes) { if (value != null && value.getBytes(StandardCharsets.UTF_8).length > maxBytes) throw new ServiceException(label + "超过允许大小"); }
    private String mapStatus(Judge0Result result, String expectedOutput) {
        return JudgeOutcome.caseStatus(result, expectedOutput);
    }
    private String summarize(List<ProgrammingSubmissionCase> rows, int passed) { if (passed == rows.size()) return "ACCEPTED"; if (passed > 0) return "PARTIAL"; for (ProgrammingSubmissionCase row : rows) if (!"WRONG_ANSWER".equals(row.getStatusCode())) return row.getStatusCode(); return "WRONG_ANSWER"; }
    private String statusMessage(String status) { if (STATUS_COMPLETED.equals(status)) return "运行完成"; if ("ACCEPTED".equals(status)) return "通过"; if ("PARTIAL".equals(status)) return "部分通过"; if ("WRONG_ANSWER".equals(status)) return "答案错误"; if ("SYNTAX_ERROR".equals(status)) return "语法错误"; if ("RUNTIME_ERROR".equals(status)) return "运行错误"; if ("TIME_LIMIT".equals(status)) return "运行超时"; if ("MEMORY_LIMIT".equals(status)) return "内存超限"; return "判题服务异常，代码和提交已保留"; }
    private int lessonQuestionScore(Long studentId, Long lessonId, Long questionId) {
        List<BizLessonQuestionDetailVo> questions = null;
        if (questionBindingService != null && studentId != null) {
            BizStudent student = studentMapper.selectBizStudentByStudentId(studentId);
            if (student != null) {
                questions = questionBindingService.selectQuestionsForClass(
                        lessonId, student.getDeptId(), student.getEntryYear(), student.getClassCode());
            }
        }
        if (questions == null) questions = lessonQuestionMapper.selectDetailsByLessonId(lessonId);
        for (BizLessonQuestionDetailVo q : questions) {
            if (questionId.equals(q.getQuestionId())) {
                return q.getQuestionScore() == null ? 0 : q.getQuestionScore().intValue();
            }
        }
        return 0;
    }
    /**
     * 预留“每分钟提交额度 + 学生锁 + 班级槽位”，返回本次占用的分钟桶键。
     *
     * 分钟桶键必须由调用方带回来：跨分钟边界失败时若按当前时间重算，会退到下一个桶，
     * 把别人的额度减掉。预留失败（学生锁被占、班级队列满）不是学生的错，就地退还额度，
     * 否则失败重试会白白吃掉每分钟的成功配额。
     */
    private String reserveRateAndSlot(BizStudent student, Long deptId, Long lessonId, Long questionId) {
        String rateKey = rateKey(student);
        long count = redisCache.incrementCounterWithTtl(rateKey, 70, TimeUnit.SECONDS);
        if (count > properties.getStudentSubmitsPerMinute()) throw new ServiceException("提交过于频繁，请稍后再试");
        try {
            String studentKey = studentLockKey(student.getStudentId(), lessonId, questionId);
            if (!Boolean.TRUE.equals(redisCache.setCacheObjectIfAbsent(studentKey, "1", 120, TimeUnit.SECONDS)))
                throw new ServiceException("本题已有提交正在判题，请等待结果或取消等待中的提交");
            String classKey = classSlotKey(student, lessonId, questionId);
            long active = redisCache.incrementCounterWithTtl(classKey, 180, TimeUnit.SECONDS);
            if (active > properties.getClassConcurrency()) {
                redisCache.decrementCounterOrDelete(classKey);
                redisCache.deleteObject(studentKey);
                throw new ServiceException("本班判题队列已满，请稍后重试");
            }
        } catch (RuntimeException e) {
            redisCache.decrementCounterOrDelete(rateKey);
            throw e;
        }
        return rateKey;
    }

    /**
     * 判题线程和重启恢复只拿得到 submissionId，这里必须把槽位还回去。
     * 班级桶键优先读提交时落库的值：学生被软删（档案查询带 del_flag='0'）或中途转班时，
     * 重新查档案会查不到人或算出新班级，导致槽位漏还或还错桶，班级额度被长期占死。
     */
    private void releaseSlot(Long submissionId, Long studentId, Long lessonId, Long questionId) {
        String classKey = readSlotClassKey(submissionId);
        if (classKey == null) {
            BizStudent student = studentMapper.selectBizStudentByStudentId(studentId);
            if (student != null) classKey = classSlotKey(student, lessonId, questionId);
        }
        releaseSlotInternal(submissionId, studentId, lessonId, questionId, classKey);
    }

    private void releaseSlot(Long submissionId, BizStudent student, Long lessonId, Long questionId) {
        releaseSlotInternal(submissionId, student.getStudentId(), lessonId, questionId,
                classSlotKey(student, lessonId, questionId));
    }

    private void releaseSlotInternal(Long submissionId, Long studentId, Long lessonId, Long questionId, String classKey) {
        if (submissionId != null) {
            // 取消和异步线程可能先后到达；释放标记保证一个提交最多归还一次班级槽位。
            if (!Boolean.TRUE.equals(redisCache.setCacheObjectIfAbsent(releasedSlotKey(submissionId), "1", 10, TimeUnit.MINUTES))) return;
            redisCache.deleteObject(slotKey(submissionId));
        }
        // 学生锁只依赖提交行上的三个 id，档案查不到也照样能释放，不能整段跳过。
        redisCache.deleteObject(studentLockKey(studentId, lessonId, questionId));
        if (classKey != null) redisCache.decrementCounterOrDelete(classKey);
    }

    private String readSlotClassKey(Long submissionId) {
        if (submissionId == null) return null;
        Object stored = redisCache.getCacheObject(slotKey(submissionId));
        return stored instanceof String ? (String) stored : null;
    }

    /** 提交未落库时退还学生锁、班级槽位和本次分钟额度；判题结束后的归还走 releaseSlot，不退额度。 */
    private void releaseReservation(BizStudent student, Long lessonId, Long questionId, String rateKey) {
        redisCache.deleteObject(studentLockKey(student.getStudentId(), lessonId, questionId));
        redisCache.decrementCounterOrDelete(classSlotKey(student, lessonId, questionId));
        if (rateKey != null) redisCache.decrementCounterOrDelete(rateKey);
    }
    private String rateKey(BizStudent s) { return "judge0:rate:" + s.getStudentId() + ":" + (System.currentTimeMillis() / 60000L); }
    private String studentLockKey(Long studentId, Long lessonId, Long questionId) { return "judge0:active:student:" + studentId + ":" + lessonId + ":" + questionId; }
    private String classSlotKey(BizStudent s, Long lessonId, Long questionId) { return "judge0:active:class:" + s.getDeptId() + ":" + s.getEntryYear() + ":" + s.getClassCode(); }
    private String slotKey(Long submissionId) { return "judge0:slot:submission:" + submissionId; }
    private String releasedSlotKey(Long submissionId) { return "judge0:released:submission:" + submissionId; }
    private String trim(String value, int max) { if (value == null) return null; String v = value.replaceAll("[\\r\\n]+", " ").trim(); return v.length() <= max ? v : v.substring(0, max); }
    /**
     * 终端回放文本必须保留中间换行：压成一行会让“提示语、输入、输出”重新粘连，看不出是谁说的。
     * 只去掉末尾多余的换行，避免历史成绩页多出一条空白行。
     */
    private String clip(String value, int max) {
        if (value == null) return null;
        int end = value.length();
        while (end > 0 && (value.charAt(end - 1) == '\n' || value.charAt(end - 1) == '\r')) end--;
        String text = value.substring(0, end);
        return text.length() <= max ? text : text.substring(0, max);
    }
    private String firstNonEmpty(String... values) { for (String v : values) if (v != null && !v.trim().isEmpty()) return v; return null; }
    private String safeMessage(Exception e) { return trim(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), 1000); }
}
