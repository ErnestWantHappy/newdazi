package com.ruoyi.business.service;

import com.ruoyi.business.domain.ProgrammingSubmission;
import com.ruoyi.business.domain.ProgrammingSubmissionCase;
import com.ruoyi.business.domain.ProgrammingTestCase;
import com.ruoyi.business.domain.BizLesson;
import com.ruoyi.business.domain.BizLessonAssignment;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.domain.ProgrammingQuestionConfig;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.business.judge.Judge0Result;
import com.ruoyi.business.judge.Judge0Properties;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.BizLessonMapper;
import com.ruoyi.business.mapper.BizStudentAnswerMapper;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.ProgrammingJudgeMapper;
import com.ruoyi.business.domain.BizStudentAnswer;
import com.ruoyi.business.domain.vo.StudentProgrammingSubmissionVo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProgrammingSubmissionServiceTest {
    @Mock private ProgrammingJudgeMapper programmingMapper;
    @Mock private BizStudentAnswerMapper studentAnswerMapper;
    @Mock private BizQuestionMapper questionMapper;
    @Mock private BizLessonAssignmentMapper lessonAssignmentMapper;
    @Mock private BizLessonMapper lessonMapper;
    @Mock private LessonClassQuestionBindingService questionBindingService;
    @Mock private Judge0Properties properties;
    private ProgrammingSubmissionService service;

    @BeforeEach
    void setUp() {
        service = new ProgrammingSubmissionService();
        ReflectionTestUtils.setField(service, "programmingMapper", programmingMapper);
        ReflectionTestUtils.setField(service, "studentAnswerMapper", studentAnswerMapper);
        ReflectionTestUtils.setField(service, "questionMapper", questionMapper);
        ReflectionTestUtils.setField(service, "lessonAssignmentMapper", lessonAssignmentMapper);
        ReflectionTestUtils.setField(service, "lessonMapper", lessonMapper);
        ReflectionTestUtils.setField(service, "questionBindingService", questionBindingService);
        ReflectionTestUtils.setField(service, "properties", properties);
    }

    @Test
    void hiddenCaseNeverCarriesOutputOrErrorToStudentHistory() {
        ProgrammingTestCase testCase = new ProgrammingTestCase();
        testCase.setTestCaseId(7L);
        testCase.setIsPublic("0");
        Judge0Result judgeResult = new Judge0Result();
        judgeResult.setStatusId(4);
        judgeResult.setStdout("secret output");
        judgeResult.setStderr("secret error");

        ProgrammingSubmissionCase row = ReflectionTestUtils.invokeMethod(service, "toCaseResult", 1L, testCase, judgeResult);

        assertEquals("WRONG_ANSWER", row.getStatusCode());
        assertNull(row.getOutputText());
        assertNull(row.getErrorSummary());
    }

    @Test
    void customRunCompletesWithoutExpectedOutputComparison() {
        ProgrammingTestCase customCase = new ProgrammingTestCase();
        customCase.setTestCaseId(0L);
        customCase.setInputText("3 5");
        customCase.setIsPublic("1");
        Judge0Result judgeResult = new Judge0Result();
        judgeResult.setStatusId(3);
        judgeResult.setStdout("8\n");

        ProgrammingSubmissionCase row = ReflectionTestUtils.invokeMethod(
                service, "toCustomCaseResult", 9L, customCase, judgeResult);

        assertEquals("COMPLETED", row.getStatusCode());
        assertEquals("8", row.getOutputText());
        verify(studentAnswerMapper, never()).upsertAnswer(any());
    }

    @Test
    void customRunRejectsInputLargerThanSixtyFourKb() {
        String input = String.join("", java.util.Collections.nCopies(65537, "a"));

        assertThrows(com.ruoyi.common.exception.ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateCustomInput", input));
    }

    @Test
    void draftWriteRechecksCurrentClassAfterTakingLock() {
        BizStudent student = new BizStudent();
        student.setStudentId(12L);
        student.setDeptId(139L);
        student.setEntryYear("2026");
        student.setClassCode("1");
        when(lessonAssignmentMapper.selectCurrentLessonByClass("2026", "1", 139L)).thenReturn(11L);
        BizLessonAssignment current = new BizLessonAssignment();
        current.setLessonId(11L);
        current.setPracticalOpen(1);
        when(lessonAssignmentMapper.selectCurrentAssignment("2026", "1", 139L)).thenReturn(current);
        BizLesson lesson = new BizLesson();
        lesson.setLessonId(11L);
        lesson.setDeptId(139L);
        when(lessonMapper.selectBizLessonByLessonId(11L)).thenReturn(lesson);
        BizLessonQuestionDetailVo python = new BizLessonQuestionDetailVo();
        python.setLessonId(11L);
        python.setQuestionId(7L);
        python.setQuestionType("practical");
        python.setPracticalMode("PYTHON");
        when(questionBindingService.selectQuestionsForClass(11L, 139L, "2026", "1"))
                .thenReturn(java.util.Collections.singletonList(python));
        BizLessonAssignment advanced = new BizLessonAssignment();
        advanced.setLessonId(12L);
        advanced.setPracticalOpen(1);
        when(lessonAssignmentMapper.selectCurrentAssignmentForUpdate("2026", "1", 139L))
                .thenReturn(advanced);

        com.ruoyi.common.exception.ServiceException error = assertThrows(
                com.ruoyi.common.exception.ServiceException.class,
                () -> service.saveDraft(student, 139L, 11L, 7L, "print(1)"));

        assertTrue(error.getMessage().contains("课程已切换"));
        verify(questionBindingService).lockClassForWrite(11L, 139L, "2026", "1");
        verify(programmingMapper, never()).upsertDraft(any());
    }

    @Test
    void serviceFailureDoesNotWriteExistingStudentAnswer() {
        ProgrammingSubmission existing = new ProgrammingSubmission();
        existing.setSubmissionId(3L);
        existing.setStatusCode("JUDGING");
        when(programmingMapper.selectSubmissionById(3L)).thenReturn(existing);

        ReflectionTestUtils.invokeMethod(service, "completeServiceFailure", existing, "Judge0 无响应");

        ArgumentCaptor<ProgrammingSubmission> submissionCaptor = ArgumentCaptor.forClass(ProgrammingSubmission.class);
        verify(programmingMapper).updateSubmissionResult(submissionCaptor.capture());
        assertEquals("SERVICE_ERROR", submissionCaptor.getValue().getStatusCode());
        assertNull(submissionCaptor.getValue().getScore());
        verify(studentAnswerMapper, never()).upsertAnswer(any());
    }

    @Test
    void pythonJudgeRequiresPythonPracticalMode() {
        BizQuestion pythonPractical = new BizQuestion();
        pythonPractical.setQuestionType("practical");
        pythonPractical.setPracticalMode("PYTHON");

        BizQuestion filePractical = new BizQuestion();
        filePractical.setQuestionType("practical");
        filePractical.setPracticalMode("FILE");

        assertEquals(true, ReflectionTestUtils.invokeMethod(service, "isPythonPractical", pythonPractical));
        assertEquals(false, ReflectionTestUtils.invokeMethod(service, "isPythonPractical", filePractical));
    }

    @Test
    void studentSubmissionResponseNeverDeclaresJudge0TokenOrRequestIp() {
        assertThrows(NoSuchMethodException.class, () -> StudentProgrammingSubmissionVo.class.getMethod("getJudge0Token"));
        assertThrows(NoSuchMethodException.class, () -> StudentProgrammingSubmissionVo.class.getMethod("getRequestIp"));
        assertThrows(NoSuchMethodException.class, () -> StudentProgrammingSubmissionVo.class.getMethod("getErrorSummary"));
    }

    @Test
    void programmingConfigurationRejectsOversizedTestCaseList() {
        ProgrammingQuestionConfig config = new ProgrammingQuestionConfig();
        config.setTimeLimitSeconds(2D);
        config.setMemoryLimitKb(131072);
        config.setMaxProcesses(2);
        config.setMaxFileSizeKb(1024);
        config.setMaxOutputKb(64);
        java.util.List<ProgrammingTestCase> cases = new java.util.ArrayList<ProgrammingTestCase>();
        for (int i = 0; i < 51; i++) {
            ProgrammingTestCase item = new ProgrammingTestCase();
            item.setCaseName("测试" + i);
            item.setExpectedOutput("ok");
            item.setScoreWeight(1D);
            item.setIsPublic(i == 0 ? "0" : "1");
            cases.add(item);
        }

        assertThrows(Exception.class, () -> ReflectionTestUtils.invokeMethod(service, "validateTestCases", cases));
    }

    @Test
    void publicQuestionPreviewReturnsOnlyPublicCasesForAnotherTeacher() {
        BizQuestion question = new BizQuestion();
        question.setQuestionType("practical");
        question.setPracticalMode("PYTHON");
        question.setIsPublic("1");
        question.setCreatorId(99L);
        when(questionMapper.selectBizQuestionByQuestionId(1755L)).thenReturn(question);
        ProgrammingTestCase publicCase = new ProgrammingTestCase();
        publicCase.setIsPublic("1");
        when(programmingMapper.selectPublicTestCases(1755L)).thenReturn(java.util.Collections.singletonList(publicCase));

        assertEquals(1, service.getTeacherPreviewCases(1755L, 2L, false).size());
        verify(programmingMapper).selectPublicTestCases(1755L);
        verify(programmingMapper, never()).selectTestCases(1755L);
    }

    @Test
    void questionOwnerEditReturnsPublicAndHiddenCases() {
        BizQuestion question = new BizQuestion();
        question.setQuestionType("practical");
        question.setPracticalMode("PYTHON");
        question.setCreatorId(2L);
        when(questionMapper.selectBizQuestionByQuestionId(1757L)).thenReturn(question);
        ProgrammingTestCase publicCase = new ProgrammingTestCase();
        publicCase.setIsPublic("1");
        ProgrammingTestCase hiddenCase = new ProgrammingTestCase();
        hiddenCase.setIsPublic("0");
        when(programmingMapper.selectTestCases(1757L)).thenReturn(
                java.util.Arrays.asList(publicCase, hiddenCase));

        assertEquals(2, service.getTeacherTestCases(1757L, 2L, false).size());
        verify(programmingMapper).selectTestCases(1757L);
        verify(programmingMapper, never()).selectPublicTestCases(1757L);
    }

    @Test
    void programmingConfigurationRequiresWeightTotalOfOneHundred() {
        ProgrammingTestCase publicCase = new ProgrammingTestCase();
        publicCase.setCaseName("公开样例");
        publicCase.setExpectedOutput("ok");
        publicCase.setIsPublic("1");
        publicCase.setScoreWeight(10D);
        ProgrammingTestCase hiddenCase = new ProgrammingTestCase();
        hiddenCase.setCaseName("隐藏测试点");
        hiddenCase.setExpectedOutput("ok");
        hiddenCase.setIsPublic("0");
        hiddenCase.setScoreWeight(10D);

        com.ruoyi.common.exception.ServiceException error = assertThrows(
                com.ruoyi.common.exception.ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateTestCases",
                        java.util.Arrays.asList(publicCase, hiddenCase)));

        assertEquals("测试点权重合计必须为 100，当前为 20", error.getMessage());
    }

    @Test
    void privateQuestionAccessReturnsForbiddenBusinessCode() {
        BizQuestion question = new BizQuestion();
        question.setQuestionType("practical");
        question.setPracticalMode("PYTHON");
        question.setCreatorId(99L);
        when(questionMapper.selectBizQuestionByQuestionId(1756L)).thenReturn(question);

        com.ruoyi.common.exception.ServiceException error = assertThrows(
                com.ruoyi.common.exception.ServiceException.class,
                () -> service.getTeacherPreviewCases(1756L, 2L, false));

        assertEquals(403, error.getCode());
    }

    @Test
    void teacherSaveCannotClaimOrClearSystemExternalId() {
        BizQuestion question = new BizQuestion();
        question.setQuestionType("practical");
        question.setPracticalMode("PYTHON");
        when(questionMapper.selectBizQuestionByQuestionId(42L)).thenReturn(question);
        ProgrammingQuestionConfig stored = new ProgrammingQuestionConfig();
        stored.setExternalId("PYV2-042");
        when(programmingMapper.selectConfig(42L)).thenReturn(stored);
        when(properties.getMaxSourceBytes()).thenReturn(65536);

        ProgrammingQuestionConfig request = new ProgrammingQuestionConfig();
        request.setExternalId("PYV2-999");
        request.setTitle("教师修改后的标题");
        request.setTimeLimitSeconds(2D);
        request.setMemoryLimitKb(131072);
        request.setMaxProcesses(8);
        request.setMaxFileSizeKb(1024);
        request.setMaxOutputKb(64);
        ProgrammingTestCase publicCase = new ProgrammingTestCase();
        publicCase.setCaseName("公开样例");
        publicCase.setExpectedOutput("ok");
        publicCase.setIsPublic("1");
        publicCase.setScoreWeight(20D);
        ProgrammingTestCase hidden = new ProgrammingTestCase();
        hidden.setCaseName("隐藏测试点");
        hidden.setExpectedOutput("ok");
        hidden.setIsPublic("0");
        hidden.setScoreWeight(80D);
        request.setTestCases(java.util.Arrays.asList(publicCase, hidden));

        service.saveTeacherConfig(42L, request, 1L, true, "admin");

        ArgumentCaptor<ProgrammingQuestionConfig> captor = ArgumentCaptor.forClass(ProgrammingQuestionConfig.class);
        verify(programmingMapper).upsertConfig(captor.capture());
        assertEquals("PYV2-042", captor.getValue().getExternalId());
    }

    @Test
    void courseAnswerKeepsSystemScoreOutOfFormalGrade() {
        // Python 系统分只作参考，不能在教师确认前写正式成绩。
        ProgrammingSubmission submission = new ProgrammingSubmission();
        submission.setStudentId(9492L);
        submission.setLessonId(371L);
        submission.setQuestionId(3337L);
        submission.setSourceCode("print(1)");
        submission.setTimeSeconds(0.015D);

        ReflectionTestUtils.invokeMethod(service, "writeExistingAnswer", submission, 0, false);

        ArgumentCaptor<BizStudentAnswer> captor = ArgumentCaptor.forClass(BizStudentAnswer.class);
        verify(studentAnswerMapper).upsertProgrammingAnswer(captor.capture());
        assertNull(captor.getValue().getScore());
    }
}
