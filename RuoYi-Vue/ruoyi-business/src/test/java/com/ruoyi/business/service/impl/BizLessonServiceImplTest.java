package com.ruoyi.business.service.impl;

import com.ruoyi.business.domain.BizLessonGuideSheetBinding;
import com.ruoyi.business.domain.BizLesson;
import com.ruoyi.business.domain.BizLessonAssignment;
import com.ruoyi.business.domain.BizTeacherClass;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.business.domain.vo.GradeGroupVo;
import com.ruoyi.business.domain.vo.LessonDetailVo;
import com.ruoyi.business.domain.vo.LessonInfoVo;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.CollaborationMapper;
import com.ruoyi.business.mapper.BizLessonMapper;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
import com.ruoyi.business.mapper.GuideSheetBindingMapper;
import com.ruoyi.business.mapper.BizTeacherClassMapper;
import com.ruoyi.business.service.AnswerDeletionGuardService;
import com.ruoyi.business.service.FlowchartService;
import com.ruoyi.business.service.LessonClassQuestionBindingService;
import com.ruoyi.business.util.AcademicYearUtils;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Date;
import java.util.Collections;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import com.ruoyi.system.mapper.SysDeptMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;

@ExtendWith(MockitoExtension.class)
class BizLessonServiceImplTest
{
    @Mock
    private GuideSheetBindingMapper guideSheetBindingMapper;
    @Mock
    private BizLessonMapper bizLessonMapper;
    @Mock
    private BizLessonAssignmentMapper lessonAssignmentMapper;
    @Mock
    private CollaborationMapper collaborationMapper;
    @Mock
    private BizLessonQuestionMapper lessonQuestionMapper;
    @Mock
    private BizTeacherClassMapper teacherClassMapper;
    @Mock
    private SysDeptMapper deptMapper;
    @Mock
    private AnswerDeletionGuardService answerDeletionGuardService;
    @Mock
    private FlowchartService flowchartService;
    @Mock
    private LessonClassQuestionBindingService lessonClassQuestionBindingService;
    @Mock
    private com.ruoyi.business.mapper.BizQuestionMapper bizQuestionMapper;
    @Mock
    private com.ruoyi.business.service.PracticalRubricSnapshotService practicalRubricSnapshotService;
    @Mock
    private com.ruoyi.business.service.StudentToolService studentToolService;
    @Mock
    private com.ruoyi.business.mapper.LessonClassScopeMapper lessonClassScopeMapper;
    @Mock
    private com.ruoyi.business.service.LessonGuideSheetBindingService lessonGuideSheetBindingService;

    @InjectMocks
    private BizLessonServiceImpl service;

    @AfterEach
    void clearSecurityContext()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void blankNewLessonIsRejected()
    {
        LessonDetailVo detail = new LessonDetailVo();
        detail.setGuideSheetEnabled(false);
        detail.setQuestions(Collections.emptyList());

        assertThrows(ServiceException.class, () -> validate(detail));
    }

    @Test
    void guideSheetOnlyLessonIsAllowedWhenTemplateIsSelected()
    {
        LessonDetailVo detail = new LessonDetailVo();
        detail.setGuideSheetEnabled(true);
        detail.setSourceSheetId(5L);
        detail.setQuestions(Collections.emptyList());

        assertDoesNotThrow(() -> validate(detail));
    }

    @Test
    void closedGuideSheetOnlyLessonCanKeepItsHistoricalBinding()
    {
        LessonDetailVo detail = new LessonDetailVo();
        detail.setLessonId(3L);
        detail.setGuideSheetEnabled(false);
        detail.setQuestions(Collections.emptyList());
        when(guideSheetBindingMapper.selectCurrentByLessonId(3L))
                .thenReturn(new BizLessonGuideSheetBinding());

        assertDoesNotThrow(() -> validate(detail));
    }

    @Test
    void ordinaryQuestionsStillRequireOneHundredPoints()
    {
        LessonDetailVo detail = new LessonDetailVo();
        detail.setGuideSheetEnabled(false);
        detail.setQuestions(Collections.singletonList(question(90)));

        assertThrows(ServiceException.class, () -> validate(detail));
    }

    @Test
    void ordinaryQuestionsAtOneHundredPointsRemainValid()
    {
        LessonDetailVo detail = new LessonDetailVo();
        detail.setGuideSheetEnabled(false);
        detail.setQuestions(Collections.singletonList(question(100)));

        assertDoesNotThrow(() -> validate(detail));
    }
    @Test
    void courseRejectsSecondPracticalQuestion()
    {
        // 一课一道操作题：新课一次提交两道操作题直接拦截
        LessonDetailVo detail = new LessonDetailVo();
        detail.setGuideSheetEnabled(false);
        detail.setQuestions(Arrays.asList(pythonQuestion(31L, 40), pythonQuestion(32L, 60)));

        assertThrows(ServiceException.class, () -> validate(detail));
    }

    @Test
    void courseAllowsSinglePracticalQuestion()
    {
        LessonDetailVo detail = new LessonDetailVo();
        detail.setGuideSheetEnabled(false);
        detail.setQuestions(Collections.singletonList(pythonQuestion(31L, 100)));

        assertDoesNotThrow(() -> validate(detail));
    }

    @Test
    void grandfatheredLessonKeepsExistingPracticalCount()
    {
        // 存量多道课（如 316）保持现状保存不拦截
        LessonDetailVo detail = new LessonDetailVo();
        detail.setLessonId(316L);
        detail.setGuideSheetEnabled(false);
        detail.setQuestions(Arrays.asList(pythonQuestion(31L, 50), pythonQuestion(32L, 50)));
        when(lessonQuestionMapper.selectDetailsByLessonId(316L))
                .thenReturn(Arrays.asList(pythonQuestion(31L, 50), pythonQuestion(32L, 50)));

        assertDoesNotThrow(() -> validate(detail));
    }

    @Test
    void grandfatheredLessonCannotAddMorePracticalQuestions()
    {
        // 存量多道课也不允许继续新增：第 3 道直接拦截
        LessonDetailVo detail = new LessonDetailVo();
        detail.setLessonId(316L);
        detail.setGuideSheetEnabled(false);
        detail.setQuestions(Arrays.asList(pythonQuestion(31L, 30), pythonQuestion(32L, 30), pythonQuestion(33L, 40)));
        when(lessonQuestionMapper.selectDetailsByLessonId(316L))
                .thenReturn(Arrays.asList(pythonQuestion(31L, 50), pythonQuestion(32L, 50)));

        assertThrows(ServiceException.class, () -> validate(detail));
    }

    @Test
    void gatePolicyPreservesExistingClassAndInitializesNewClass()
    {
        LessonDetailVo detail = new LessonDetailVo();
        detail.setInitialTheoryOpen(Boolean.TRUE);
        detail.setInitialPracticalOpen(Boolean.FALSE);

        BizLessonAssignment existing = new BizLessonAssignment();
        existing.setTheoryOpen(0);
        existing.setPracticalOpen(1);
        BizLessonAssignment rebuilt = new BizLessonAssignment();
        ReflectionTestUtils.invokeMethod(service, "applyInitialGatePolicy", rebuilt, existing, detail);
        assertEquals(Integer.valueOf(0), rebuilt.getTheoryOpen());
        assertEquals(Integer.valueOf(1), rebuilt.getPracticalOpen());

        BizLessonAssignment added = new BizLessonAssignment();
        ReflectionTestUtils.invokeMethod(service, "applyInitialGatePolicy", added, null, detail);
        assertEquals(Integer.valueOf(1), added.getTheoryOpen());
        assertEquals(Integer.valueOf(0), added.getPracticalOpen());
    }

    @Test
    void teacherWithoutLessonsStillGetsStablePolicyDefaults()
    {
        loginTeacher();
        when(bizLessonMapper.selectAdvancePolicyByTeacher(8L, 10L)).thenReturn(null);

        Map<String, Object> result = service.getTeacherAdvancePolicy();

        assertFalse((Boolean) result.get("hasPolicy"));
        assertFalse((Boolean) result.get("autoAdvanceEnabled"));
        assertEquals(50, result.get("autoAdvanceThresholdPct"));
        assertEquals(new BigDecimal("2.0"), result.get("autoAdvanceDelayHours"));
    }

    @Test
    void savingPolicyPersistsEvenWhenNoLessonExists()
    {
        loginTeacher();
        LessonDetailVo request = new LessonDetailVo();
        request.setAutoAdvanceEnabled(Boolean.TRUE);
        request.setAutoAdvanceThresholdPct(70);
        request.setAutoAdvanceDelayHours(new BigDecimal("0.25"));
        BizLesson stored = new BizLesson();
        stored.setAutoAdvanceEnabled(Boolean.TRUE);
        stored.setAutoAdvanceThresholdPct(70);
        stored.setAutoAdvanceDelayHours(new BigDecimal("0.5"));
        when(bizLessonMapper.selectAdvancePolicyByTeacher(8L, 10L)).thenReturn(stored);
        when(bizLessonMapper.updateAdvancePolicyByCreator(
                8L, "teacher", 10L, true, 70, new BigDecimal("0.5"), "teacher"))
                .thenReturn(0);

        Map<String, Object> result = service.updateTeacherAdvancePolicy(request);

        assertTrue((Boolean) result.get("hasPolicy"));
        assertEquals(0, result.get("updatedLessons"));
        verify(bizLessonMapper).upsertAdvancePolicy(
                8L, 10L, true, 70, new BigDecimal("0.5"), "teacher");
        verify(lessonAssignmentMapper).clearReadyTimesByTeacher(8L, "teacher", 10L);
    }

    @Test
    void newAssessmentInheritsPolicyButAttendanceAlwaysDisablesAdvance()
    {
        BizLesson policy = new BizLesson();
        policy.setAutoAdvanceEnabled(Boolean.TRUE);
        policy.setAutoAdvanceThresholdPct(80);
        policy.setAutoAdvanceDelayHours(new BigDecimal("3.0"));
        when(bizLessonMapper.selectAdvancePolicyByTeacher(8L, 10L)).thenReturn(policy);
        BizLesson assessment = new BizLesson();

        ReflectionTestUtils.invokeMethod(service, "applyTeacherAdvancePolicyToLesson",
                assessment, 8L, 10L, "assessment");

        assertTrue(assessment.getAutoAdvanceEnabled());
        assertEquals(80, assessment.getAutoAdvanceThresholdPct());
        assertEquals(new BigDecimal("3.0"), assessment.getAutoAdvanceDelayHours());

        BizLesson attendance = new BizLesson();
        ReflectionTestUtils.invokeMethod(service, "applyTeacherAdvancePolicyToLesson",
                attendance, 8L, 10L, "attendance");
        assertFalse(attendance.getAutoAdvanceEnabled());
        assertEquals(50, attendance.getAutoAdvanceThresholdPct());
    }

    @Test
    void dashboardKeepsLessonsInTheirPersistedCohortAcrossAcademicYears()
    {
        loginTeacher();
        int academicStartYear = AcademicYearUtils.resolveAcademicStartYear(LocalDate.now());
        String ninthGradeEntryYear = String.valueOf(academicStartYear - 2);
        String eighthGradeEntryYear = String.valueOf(academicStartYear - 1);
        SysDept school = new SysDept();
        school.setDeptId(10L);
        school.setSchoolType("2");
        when(deptMapper.selectDeptById(10L)).thenReturn(school);
        when(teacherClassMapper.selectBizTeacherClassList(org.mockito.ArgumentMatchers.any()))
                .thenReturn(Arrays.asList(teacherClass(ninthGradeEntryYear, "1"),
                        teacherClass(eighthGradeEntryYear, "1")));

        LessonInfoVo ninthGradeLesson = lessonInfo(24L, ninthGradeEntryYear);
        LessonInfoVo eighthGradeLesson = lessonInfo(25L, eighthGradeEntryYear);
        when(bizLessonMapper.selectLessonsByEntryYearAndCreator(ninthGradeEntryYear, "teacher", 10L))
                .thenReturn(Collections.singletonList(ninthGradeLesson));
        when(bizLessonMapper.selectLessonsByEntryYearAndCreator(eighthGradeEntryYear, "teacher", 10L))
                .thenReturn(Collections.singletonList(eighthGradeLesson));
        when(bizLessonMapper.selectSharedLessonsByEntryYearAndUser(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq(8L),
                org.mockito.ArgumentMatchers.eq(10L), org.mockito.ArgumentMatchers.eq("teacher")))
                .thenReturn(Collections.emptyList());
        when(collaborationMapper.selectOpenLessonIdsByLessonIds(
                org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.eq(10L)))
                .thenReturn(Collections.singletonList(24L));
        List<GradeGroupVo> groups = service.getTeacherDashboardData();

        GradeGroupVo ninthGradeGroup = groups.stream()
                .filter(g -> ninthGradeEntryYear.equals(g.getEntryYear())).findFirst().orElse(null);
        GradeGroupVo eighthGradeGroup = groups.stream()
                .filter(g -> eighthGradeEntryYear.equals(g.getEntryYear())).findFirst().orElse(null);
        assertNotNull(ninthGradeGroup);
        assertNotNull(eighthGradeGroup);
        assertEquals(Collections.singletonList(ninthGradeLesson), ninthGradeGroup.getLessons());
        assertEquals(Collections.singletonList(eighthGradeLesson), eighthGradeGroup.getLessons());
        assertTrue(ninthGradeLesson.isHasCollaboration());
        assertFalse(eighthGradeLesson.isHasCollaboration());
        assertEquals("九年级", ninthGradeGroup.getGradeName());
        assertEquals("八年级", eighthGradeGroup.getGradeName());
        verify(lessonAssignmentMapper).selectAssignmentsByLessonIds(
                org.mockito.ArgumentMatchers.argThat(ids -> ids.size() == 2
                        && ids.contains(24L) && ids.contains(25L)),
                org.mockito.ArgumentMatchers.eq(10L));
        verify(lessonAssignmentMapper, never()).selectClassCodesByLessonIdAndEntryYear(
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void dashboardOnlyShowsManagedClassesOnSharedCourses()
    {
        loginTeacher();
        int academicStartYear = AcademicYearUtils.resolveAcademicStartYear(LocalDate.now());
        String entryYear = String.valueOf(academicStartYear - 1);
        SysDept school = new SysDept();
        school.setDeptId(10L);
        school.setSchoolType("2");
        when(deptMapper.selectDeptById(10L)).thenReturn(school);
        when(teacherClassMapper.selectBizTeacherClassList(org.mockito.ArgumentMatchers.any()))
                .thenReturn(Collections.singletonList(teacherClass(entryYear, "10")));
        when(bizLessonMapper.selectLessonsByEntryYearAndCreator(entryYear, "teacher", 10L))
                .thenReturn(Collections.emptyList());
        LessonInfoVo sharedLesson = lessonInfo(259L, entryYear);
        sharedLesson.setCourseType("shared");
        when(bizLessonMapper.selectSharedLessonsByEntryYearAndUser(entryYear, 8L, 10L, "teacher"))
                .thenReturn(Collections.singletonList(sharedLesson));
        BizLessonAssignment managed = assignment(259L, entryYear, "10");
        BizLessonAssignment unrelated = assignment(259L, entryYear, "11");
        when(lessonAssignmentMapper.selectAssignmentsByLessonIds(Collections.singletonList(259L), 10L))
                .thenReturn(Arrays.asList(managed, unrelated));

        List<GradeGroupVo> groups = service.getTeacherDashboardData();

        assertEquals(Collections.singletonList("10班"), groups.get(0).getLessons().get(0).getAssignedClasses());
    }

    @Test
    void deletingAnotherTeachersLessonChecksOwnershipBeforeAnswerHistory()
    {
        loginTeacher();
        BizLesson sharedLesson = new BizLesson();
        sharedLesson.setLessonId(259L);
        sharedLesson.setDeptId(10L);
        sharedLesson.setCreatorId(99L);
        sharedLesson.setCreateBy("other-teacher");
        when(bizLessonMapper.selectBizLessonByLessonId(259L)).thenReturn(sharedLesson);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.deleteBizLessonByLessonId(259L));

        assertEquals("无权管理该课程", error.getMessage());
        verify(answerDeletionGuardService, never()).assertLessonsDeletable(
                org.mockito.ArgumentMatchers.any(Long[].class));
    }

    @Test
    void savingLessonCarriesOverAutoAdvanceReadyTime()
    {
        Date readyAt = new Date(1_761_000_000_000L);
        BizLessonAssignment previous = new BizLessonAssignment();
        previous.setAutoAdvanceReadyTime(readyAt);
        BizLessonAssignment rebuilt = new BizLessonAssignment();

        ReflectionTestUtils.invokeMethod(service, "carryOverReadyTime", rebuilt, previous);

        assertEquals(readyAt, rebuilt.getAutoAdvanceReadyTime());

        BizLessonAssignment added = new BizLessonAssignment();
        ReflectionTestUtils.invokeMethod(service, "carryOverReadyTime", added, null);
        assertNull(added.getAutoAdvanceReadyTime());
    }

    @Test
    void creatorCanManageLessonAfterChangingDepartments()
    {
        loginTeacher();
        BizLesson lesson = new BizLesson();
        lesson.setLessonId(259L);
        lesson.setDeptId(99L);
        lesson.setCreatorId(8L);
        lesson.setCreateBy("teacher");
        when(bizLessonMapper.selectBizLessonByLessonId(259L)).thenReturn(lesson);

        assertDoesNotThrow(() -> service.selectBizLessonByLessonId(259L));
    }

    @Test
    void nonCreatorCannotManageLessonAcrossDepartments()
    {
        loginTeacher();
        BizLesson lesson = new BizLesson();
        lesson.setLessonId(259L);
        lesson.setDeptId(99L);
        lesson.setCreatorId(99L);
        lesson.setCreateBy("other-teacher");
        when(bizLessonMapper.selectBizLessonByLessonId(259L)).thenReturn(lesson);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.selectBizLessonByLessonId(259L));

        assertEquals("无权管理该课程", error.getMessage());
    }

    @Test
    void adminEditingOtherSchoolLessonUsesExistingLessonDeptIdForBindingGuard()
    {
        SysUser adminUser = new SysUser();
        adminUser.setUserId(1L);
        adminUser.setDeptId(100L);
        adminUser.setUserName("admin");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        new LoginUser(1L, 100L, adminUser, Collections.emptySet()),
                        null, Collections.emptyList()));

        BizLesson existing = new BizLesson();
        existing.setLessonId(236L);
        existing.setDeptId(139L);
        existing.setEntryYear("2020");
        existing.setGrade(6L);
        existing.setLessonNum(1);
        existing.setLessonScope("regular");
        when(bizLessonMapper.selectBizLessonByLessonId(236L)).thenReturn(existing);
        when(bizLessonMapper.updateBizLesson(org.mockito.ArgumentMatchers.any())).thenReturn(1);
        doThrow(new ServiceException("班级4已有作答"))
                .when(lessonClassQuestionBindingService)
                .prepareQuestionChange(
                        org.mockito.ArgumentMatchers.eq(236L),
                        org.mockito.ArgumentMatchers.eq(139L),
                        org.mockito.ArgumentMatchers.eq("2020"),
                        org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.eq("admin"));

        LessonDetailVo detail = new LessonDetailVo();
        detail.setLessonId(236L);
        detail.setLessonTitle("测试");
        detail.setGrade(6L);
        detail.setEntryYear("2020");
        detail.setSemester("1");
        detail.setGuideSheetEnabled(false);
        detail.setQuestions(Collections.singletonList(question(100)));

        ServiceException error = assertThrows(ServiceException.class, () -> service.saveLessonDetails(detail));
        assertEquals("班级4已有作答", error.getMessage());
        verify(lessonClassQuestionBindingService).prepareQuestionChange(
                org.mockito.ArgumentMatchers.eq(236L),
                org.mockito.ArgumentMatchers.eq(139L),
                org.mockito.ArgumentMatchers.eq("2020"),
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq("admin"));
    }

    @Test
    void repeatedLessonDeleteIsIdempotent()
    {
        loginTeacher();
        when(bizLessonMapper.selectBizLessonByLessonId(283L)).thenReturn(null);

        int affected = service.deleteBizLessonByLessonId(283L);

        assertEquals(0, affected);
        verify(answerDeletionGuardService, never()).assertLessonsDeletable(
                org.mockito.ArgumentMatchers.any(Long[].class));
    }

    @Test
    void dashboardLoadsLessonsForGraduatedEntryYear()
    {
        // 小学 2020 级在 7 月 20 日后为「已毕业」(gradeId=-1)，旧逻辑因 gradeId>0 才装课导致空卡片。
        loginTeacher();
        int academicStartYear = AcademicYearUtils.resolveAcademicStartYear(LocalDate.now());
        String graduatedEntryYear = String.valueOf(academicStartYear - 6);
        SysDept school = new SysDept();
        school.setDeptId(10L);
        school.setSchoolType("1");
        when(deptMapper.selectDeptById(10L)).thenReturn(school);
        when(teacherClassMapper.selectBizTeacherClassList(org.mockito.ArgumentMatchers.any()))
                .thenReturn(Collections.singletonList(teacherClass(graduatedEntryYear, "1")));

        LessonInfoVo graduatedLesson = lessonInfo(201L, graduatedEntryYear);
        when(bizLessonMapper.selectLessonsByEntryYearAndCreator(graduatedEntryYear, "teacher", 10L))
                .thenReturn(Collections.singletonList(graduatedLesson));
        when(bizLessonMapper.selectSharedLessonsByEntryYearAndUser(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq(8L),
                org.mockito.ArgumentMatchers.eq(10L), org.mockito.ArgumentMatchers.eq("teacher")))
                .thenReturn(Collections.emptyList());
        List<GradeGroupVo> groups = service.getTeacherDashboardData();

        GradeGroupVo graduatedGroup = groups.stream()
                .filter(g -> graduatedEntryYear.equals(g.getEntryYear())).findFirst().orElse(null);
        assertNotNull(graduatedGroup);
        assertEquals("已毕业", graduatedGroup.getGradeName());
        assertEquals(Long.valueOf(-1L), graduatedGroup.getGradeId());
        assertEquals(Collections.singletonList(graduatedLesson), graduatedGroup.getLessons());
    }

    @Test
    void persistedLessonEntryYearCannotDriftDuringEdit()
    {
        BizLesson existing = new BizLesson();
        existing.setEntryYear("2024");

        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(
                service, "preserveLessonEntryYear", existing, "2024"));
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(
                service, "preserveLessonEntryYear", existing, "2025"));
    }

    @Test
    void persistedLessonOpeningGradeCannotDriftDuringEdit()
    {
        BizLesson existing = new BizLesson();
        existing.setGrade(8L);

        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(
                service, "preserveLessonGrade", existing, 8L));
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(
                service, "preserveLessonGrade", existing, 9L));
    }

    @Test
    void ordinaryCreateAlwaysWritesCreateTime()
    {
        loginTeacher();
        BizLesson lesson = new BizLesson();
        lesson.setEntryYear("2025");
        lesson.setGrade(8L);

        service.insertBizLesson(lesson);

        ArgumentCaptor<BizLesson> captor = ArgumentCaptor.forClass(BizLesson.class);
        verify(bizLessonMapper).insertBizLesson(captor.capture());
        assertNotNull(captor.getValue().getCreateTime());
    }

    @Test
    void teacherEditAlwaysWritesUpdateTime()
    {
        loginTeacher();
        BizLesson existing = new BizLesson();
        existing.setLessonId(10L);
        existing.setCreatorId(8L);
        existing.setDeptId(10L);
        existing.setEntryYear("2025");
        existing.setGrade(8L);
        existing.setLessonNum(3);
        when(bizLessonMapper.selectBizLessonByLessonId(10L)).thenReturn(existing);
        when(bizLessonMapper.updateBizLesson(org.mockito.ArgumentMatchers.any())).thenReturn(1);
        BizLesson update = new BizLesson();
        update.setLessonId(10L);
        update.setEntryYear("2025");

        service.updateBizLesson(update);

        ArgumentCaptor<BizLesson> captor = ArgumentCaptor.forClass(BizLesson.class);
        verify(bizLessonMapper).updateBizLesson(captor.capture());
        assertNotNull(captor.getValue().getUpdateTime());
        assertEquals(Long.valueOf(8L), captor.getValue().getGrade());
        assertEquals(Integer.valueOf(3), captor.getValue().getLessonNum());
    }

    @Test
    void newLessonNumberUsesOnlySameCohortAndOpeningGrade()
    {
        loginTeacher();
        BizLesson lesson = new BizLesson();
        lesson.setEntryYear("2024");
        lesson.setGrade(9L);
        when(bizLessonMapper.selectMaxLessonNumByEntryYearGradeAndCreator(
                "2024", 9L, 8L, "teacher", 10L)).thenReturn(0);

        service.insertBizLesson(lesson);

        ArgumentCaptor<BizLesson> captor = ArgumentCaptor.forClass(BizLesson.class);
        verify(bizLessonMapper).insertBizLesson(captor.capture());
        assertEquals(Integer.valueOf(1), captor.getValue().getLessonNum());
    }

    @Test
    void randomPoolUsesDrawnScoresAndKeepsTypingAndPracticalScores()
    {
        LessonDetailVo detail = randomLesson();
        assertDoesNotThrow(() -> validate(detail));
        detail.setRandomChoiceCount(2);
        assertThrows(ServiceException.class, () -> validate(detail));
    }

    @Test
    void randomSubsetRejectsDifferentScores()
    {
        LessonDetailVo detail = randomLesson();
        detail.getQuestions().get(1).setQuestionScore(25L);
        assertThrows(ServiceException.class, () -> validate(detail));
    }

    @Test
    void zeroOrOversizedDrawCountIncludesAllCandidates()
    {
        LessonDetailVo detail = new LessonDetailVo();
        detail.setShuffleMode(2);
        detail.setQuestions(Arrays.asList(typedQuestion("choice", 40), typedQuestion("choice", 60)));
        detail.setRandomChoiceCount(0);
        assertDoesNotThrow(() -> validate(detail));
        detail.setRandomChoiceCount(10);
        assertDoesNotThrow(() -> validate(detail));
        detail.setRandomChoiceCount(-1);
        assertThrows(ServiceException.class, () -> validate(detail));
        detail.setRandomChoiceCount(null);
        assertDoesNotThrow(() -> validate(detail));
    }

    @Test
    void fixedAndShuffledModesStillCountWholePool()
    {
        LessonDetailVo detail = randomLesson();
        for (int mode : new int[] {0, 1})
        {
            detail.setShuffleMode(mode);
            assertThrows(ServiceException.class, () -> validate(detail));
        }
    }

    private LessonDetailVo randomLesson()
    {
        LessonDetailVo detail = new LessonDetailVo();
        detail.setShuffleMode(2);
        detail.setRandomChoiceCount(1);
        detail.setRandomJudgmentCount(1);
        detail.setQuestions(Arrays.asList(typedQuestion("choice", 20), typedQuestion("choice", 20),
                typedQuestion("judgment", 10), typedQuestion("judgment", 10),
                typedQuestion("typing", 30), typedQuestion("practical", 40)));
        return detail;
    }

    private BizLessonQuestionDetailVo typedQuestion(String type, long score)
    {
        BizLessonQuestionDetailVo question = question(score);
        question.setQuestionType(type);
        return question;
    }

    private BizLessonQuestionDetailVo question(long score)
    {
        BizLessonQuestionDetailVo question = new BizLessonQuestionDetailVo();
        question.setQuestionId(9L);
        question.setQuestionScore(score);
        return question;
    }

    private BizLessonQuestionDetailVo pythonQuestion(Long questionId, long score)
    {
        BizLessonQuestionDetailVo question = question(score);
        question.setQuestionId(questionId);
        question.setQuestionType("practical");
        question.setPracticalMode("PYTHON");
        return question;
    }

    private BizTeacherClass teacherClass(String entryYear, String classCode)
    {
        BizTeacherClass teacherClass = new BizTeacherClass();
        teacherClass.setUserId(8L);
        teacherClass.setDeptId(10L);
        teacherClass.setEntryYear(entryYear);
        teacherClass.setClassCode(classCode);
        return teacherClass;
    }

    private BizLessonAssignment assignment(Long lessonId, String entryYear, String classCode)
    {
        BizLessonAssignment assignment = new BizLessonAssignment();
        assignment.setLessonId(lessonId);
        assignment.setEntryYear(entryYear);
        assignment.setClassCode(classCode);
        assignment.setDeptId(10L);
        return assignment;
    }

    private LessonInfoVo lessonInfo(Long lessonId, String entryYear)
    {
        LessonInfoVo lesson = new LessonInfoVo();
        lesson.setLessonId(lessonId);
        lesson.setEntryYear(entryYear);
        return lesson;
    }

    private void validate(LessonDetailVo detail)
    {
        ReflectionTestUtils.invokeMethod(service, "validateLessonContent", detail);
    }

    private void loginTeacher()
    {
        SysUser user = new SysUser();
        user.setUserId(8L);
        user.setDeptId(10L);
        user.setUserName("teacher");
        LoginUser loginUser = new LoginUser(8L, 10L, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, Collections.emptyList()));
    }
}
