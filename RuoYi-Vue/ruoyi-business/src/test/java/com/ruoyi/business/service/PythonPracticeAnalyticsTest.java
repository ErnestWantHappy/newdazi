package com.ruoyi.business.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.mapper.BizExtensionClassMapper;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.mapper.BizTeacherClassMapper;
import com.ruoyi.business.mapper.DataLabMapper;
import com.ruoyi.business.mapper.ProgrammingJudgeMapper;
import com.ruoyi.business.mapper.PythonPracticeMapper;
import com.ruoyi.system.mapper.SysDeptMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 学情口径回归：最近/曾通过/未做/判题中必须分清，薄弱题常见问题不能用“未做”冒充真实判题错误。 */
class PythonPracticeAnalyticsTest {

    @Test
    void weakQuestionCommonFailureUsesRealJudgeStatusInsteadOfNotStarted() {
        PythonPracticeService service = serviceWithPlan(5, Arrays.asList(
                cell(1L, "WRONG_ANSWER", "0"), cell(2L, "SYNTAX_ERROR", "0"),
                cell(3L, "WRONG_ANSWER", "0"), cell(4L, "JUDGING", "0"),
                cell(5L, null, null)));
        Map<String, Object> result = service.analytics(1L, 2L, "2021", "5", 1L);
        @SuppressWarnings("unchecked") List<Map<String, Object>> questions =
                (List<Map<String, Object>>) result.get("questions");
        Map<String, Object> question = questions.get(0);
        // 4 人尝试且未通过（含 1 人判题中），但常见问题只统计真正有判题结果的 3 人。
        assertEquals(4, question.get("failed_student_count"));
        assertEquals("答案错误", question.get("common_failure_label"));
        assertEquals("WRONG_ANSWER", question.get("common_failure"));
        assertEquals(0, question.get("passed_student_count"));
        // 比率分母以矩阵学生数（5）为准，不信任题目 SQL 单独算出的 target（mock 故意给 2）。
        assertEquals(80D, (Double) question.get("attemptRate"));
        assertEquals(1, question.get("untouched_student_count"));
    }

    @Test
    void statusLabelDistinguishesEverPassedLatestFailedAndJudgeErrors() {
        PythonPracticeService service = new PythonPracticeService();
        assertEquals("曾通过", ReflectionTestUtils.invokeMethod(service, "statusLabel", "PASSED_BEFORE"));
        assertEquals("答案错误", ReflectionTestUtils.invokeMethod(service, "statusLabel", "WRONG_ANSWER"));
        assertEquals("语法错误", ReflectionTestUtils.invokeMethod(service, "statusLabel", "SYNTAX_ERROR"));
        assertEquals("运行超时", ReflectionTestUtils.invokeMethod(service, "statusLabel", "TIME_LIMIT"));
        assertEquals("判题服务异常", ReflectionTestUtils.invokeMethod(service, "statusLabel", "SERVICE_ERROR"));
        assertEquals("未做", ReflectionTestUtils.invokeMethod(service, "statusLabel", (Object) null));
    }

    @Test
    void pythonCellSeparatesEverPassedFromLatestStatusAndIgnoresSampleRuns() {
        PythonPracticeService service = new PythonPracticeService();
        Map<String, Object> raw = new HashMap<>();
        raw.put("practical_mode", "PYTHON");
        raw.put("progress_id", 10L);
        raw.put("passed_flag", "1");
        raw.put("status_code", "WRONG_ANSWER");
        raw.put("score", 40);
        raw.put("best_score", 100);
        raw.put("progress_submit_count", 3);
        Map<String, Object> cell = ReflectionTestUtils.invokeMethod(service, "analyticsCell", raw);
        assertEquals("PASSED_BEFORE", cell.get("status"));
        assertEquals(true, cell.get("ever_passed"));
        assertEquals(false, cell.get("latest_passed"));
        assertEquals(true, cell.get("completed"));
        assertEquals(false, cell.get("latest_completed"));
        assertEquals(40, cell.get("latest_score"));
        assertEquals(100, cell.get("best_score"));

        raw.put("status_code", "JUDGING");
        cell = ReflectionTestUtils.invokeMethod(service, "analyticsCell", raw);
        assertEquals("JUDGING", cell.get("status"));
        assertEquals(true, cell.get("completed"));

        raw.put("progress_id", null);
        raw.put("submission_id", null);
        cell = ReflectionTestUtils.invokeMethod(service, "analyticsCell", raw);
        assertEquals("NOT_STARTED", cell.get("status"));
        assertEquals(false, cell.get("attempted"));
    }

    @Test
    void dataLabCellTreatsAnyFormalSubmissionAsCompleted() {
        PythonPracticeService service = new PythonPracticeService();
        Map<String, Object> raw = new HashMap<>();
        raw.put("practical_mode", "DATA_LAB");
        raw.put("lab_submission_id", 77L);
        raw.put("lab_score", 60);
        raw.put("lab_max_score", 100);
        raw.put("lab_revision", 2L);
        Map<String, Object> cell = ReflectionTestUtils.invokeMethod(service, "analyticsCell", raw);
        assertEquals("SCORED", cell.get("status"));
        assertEquals(true, cell.get("completed"));
        assertEquals(true, cell.get("latest_completed"));
        assertEquals(false, cell.get("ever_passed"));
        assertEquals(2L, ((Number) cell.get("submit_count")).longValue());
    }

    @Test
    void knowledgePointPassRateUsesEverPassedSameAsQuestionPassRate() {
        List<Map<String, Object>> students = new ArrayList<>();
        Map<String, Object> student = new HashMap<>();
        student.put("attempted_count", 1);
        student.put("latest_completed_count", 0);
        students.add(student);
        Map<String, Object> cell = new HashMap<>();
        cell.put("attempted", true);
        cell.put("ever_passed", true);
        cell.put("latest_passed", false);
        cell.put("knowledge_points", "循环,函数");
        Map<String, Object> charts = ReflectionTestUtils.invokeMethod(new PythonPracticeService(),
                "analyticsCharts", students, Collections.singletonList(cell), 2, Collections.emptyList());
        @SuppressWarnings("unchecked") List<Map<String, Object>> knowledge =
                (List<Map<String, Object>>) charts.get("knowledgePoints");
        assertEquals(2, knowledge.size());
        for (Map<String, Object> row : knowledge) assertEquals(100D, (Double) row.get("rate"));
        @SuppressWarnings("unchecked") Map<String, Object> completion =
                (Map<String, Object>) charts.get("completion");
        assertEquals(1, completion.get("partial"));
        assertEquals(0, completion.get("allPassed"));
    }

    @Test
    void analyticsStudentRejectsStudentOutsidePlanAndLimitsRecentSubmissionsToFormal() {
        PythonPracticeMapper mapper = planMapper(2);
        PythonPracticeService service = serviceWith(mapper, Arrays.asList(
                cell(1L, "PARTIAL", "0"), cell(2L, "ACCEPTED", "1")));
        assertThrows(com.ruoyi.common.exception.ServiceException.class,
                () -> service.analyticsStudent(1L, 2L, "2021", "5", 999L, 1L));

        List<Map<String, Object>> history = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            Map<String, Object> submission = new HashMap<>();
            submission.put("submission_id", (long) index);
            submission.put("submit_type", index % 2 == 0 ? "RUN" : "SUBMIT");
            submission.put("status_code", "WRONG_ANSWER");
            submission.put("score", 30);
            history.add(submission);
        }
        when(mapper.selectSubmissions(eq(1L), eq("BASE_VERSION"), eq(1L), anyLong())).thenReturn(history);
        Map<String, Object> detail = service.analyticsStudent(1L, 2L, "2021", "5", 1L, 1L);
        @SuppressWarnings("unchecked") List<Map<String, Object>> cells =
                (List<Map<String, Object>>) detail.get("cells");
        @SuppressWarnings("unchecked") List<Map<String, Object>> recent =
                (List<Map<String, Object>>) cells.get(0).get("recent_submissions");
        assertEquals(4, recent.size());
        for (Map<String, Object> item : recent) {
            assertEquals(1L, ((Number) item.get("submission_id")).longValue() % 2);
        }
    }

    private PythonPracticeService serviceWithPlan(int studentCount, List<Map<String, Object>> rawCells) {
        return serviceWith(planMapper(studentCount), rawCells);
    }

    private PythonPracticeMapper planMapper(int studentCount) {
        PythonPracticeMapper mapper = mock(PythonPracticeMapper.class);
        Map<String, Object> plan = new HashMap<>();
        plan.put("plan_id", 1L);
        plan.put("plan_version_id", 1L);
        plan.put("dept_id", 2L);
        plan.put("plan_scope", "regular");
        plan.put("version_no", 1);
        when(mapper.selectPlanByVersion(1L)).thenReturn(plan);
        when(mapper.countPlanClass(1L, 2L, "2021", "5")).thenReturn(1);
        List<Map<String, Object>> students = new ArrayList<>();
        for (long index = 1; index <= studentCount; index++) {
            Map<String, Object> student = new HashMap<>();
            student.put("student_id", index);
            student.put("student_no", String.valueOf(index));
            student.put("user_name", "stu" + index);
            student.put("entry_year", "2021");
            student.put("class_code", "5");
            students.add(student);
        }
        when(mapper.selectPlanAnalyticsStudents(eq(1L), eq(2L), eq("2021"), eq("5"), isNull())).thenReturn(students);
        Map<String, Object> question = new HashMap<>();
        question.put("question_id", 100L);
        question.put("sort_no", 1);
        question.put("question_title", "循环求和");
        // 故意与矩阵学生数不一致，验证服务层以 students.size() 为分母。
        question.put("target_student_count", 2);
        when(mapper.selectPlanAnalyticsQuestions(1L, 2L, "2021", "5")).thenReturn(Collections.singletonList(question));
        when(mapper.selectPlanAnalyticsSubmissionTrend(1L, 2L, "2021", "5", 14)).thenReturn(Collections.emptyList());
        return mapper;
    }

    private PythonPracticeService serviceWith(PythonPracticeMapper mapper, List<Map<String, Object>> rawCells) {
        PythonPracticeService service = new PythonPracticeService();
        ReflectionTestUtils.setField(service, "mapper", mapper);
        ReflectionTestUtils.setField(service, "extensionMapper", mock(BizExtensionClassMapper.class));
        ReflectionTestUtils.setField(service, "extensionService", mock(ExtensionClassService.class));
        ReflectionTestUtils.setField(service, "dataLabMapper", mock(DataLabMapper.class));
        ReflectionTestUtils.setField(service, "questionMapper", mock(BizQuestionMapper.class));
        ReflectionTestUtils.setField(service, "judgeMapper", mock(ProgrammingJudgeMapper.class));
        ReflectionTestUtils.setField(service, "studentMapper", mock(BizStudentMapper.class));
        ReflectionTestUtils.setField(service, "teacherClassMapper", mock(BizTeacherClassMapper.class));
        ReflectionTestUtils.setField(service, "deptMapper", mock(SysDeptMapper.class));
        List<Map<String, Object>> cells = new ArrayList<>();
        for (Map<String, Object> raw : rawCells) {
            raw.put("question_id", 100L);
            raw.put("sort_no", 1);
            raw.put("practical_mode", "PYTHON");
            if (raw.get("status_code") != null) raw.put("progress_id", 9L);
            cells.add(raw);
        }
        when(mapper.selectPlanAnalyticsCells(1L, 2L, "2021", "5", null)).thenReturn(cells);
        return service;
    }

    private Map<String, Object> cell(long studentId, String statusCode, String passedFlag) {
        Map<String, Object> raw = new HashMap<>();
        raw.put("student_id", studentId);
        raw.put("status_code", statusCode);
        raw.put("passed_flag", passedFlag);
        raw.put("best_score", 0);
        raw.put("progress_submit_count", 1);
        return raw;
    }
}
