package com.ruoyi.business.service.impl;

import com.ruoyi.business.domain.BizLesson;
import com.ruoyi.business.domain.BizLessonQuestion;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.business.domain.vo.LessonDetailVo;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.BizLessonMapper;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.GuideSheetBindingMapper;
import com.ruoyi.business.mapper.LessonClassScopeMapper;
import com.ruoyi.business.service.FlowchartService;
import com.ruoyi.business.service.LessonGuideSheetBindingService;
import com.ruoyi.business.service.LessonClassQuestionBindingService;
import com.ruoyi.business.service.PracticalRubricSnapshotService;
import com.ruoyi.business.service.StudentAnswerArchiveService;
import com.ruoyi.business.service.StudentToolService;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 课程保存只写课程级打字时长覆盖，不修改共享题库；同时验证旧客户端省略时长时保留原覆盖。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LessonTypingDurationOverrideServiceTest
{
    @Mock private GuideSheetBindingMapper guideSheetBindingMapper;
    @Mock private BizLessonMapper bizLessonMapper;
    @Mock private BizLessonAssignmentMapper lessonAssignmentMapper;
    @Mock private BizLessonQuestionMapper lessonQuestionMapper;
    @Mock private BizQuestionMapper bizQuestionMapper;
    @Mock private LessonClassScopeMapper lessonClassScopeMapper;
    @Mock private FlowchartService flowchartService;
    @Mock private PracticalRubricSnapshotService practicalRubricSnapshotService;
    @Mock private StudentToolService studentToolService;
    @Mock private StudentAnswerArchiveService studentAnswerArchiveService;
    @Mock private LessonClassQuestionBindingService lessonClassQuestionBindingService;
    @Mock private LessonGuideSheetBindingService lessonGuideSheetBindingService;

    @InjectMocks
    private BizLessonServiceImpl service;

    @AfterEach
    void clearSecurityContext()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void otherTeachersTypingQuestionOnlyWritesCourseOverride()
    {
        loginTeacher();
        prepareExistingLesson(100L, 77L, 8);
        BizQuestion sharedQuestion = typingQuestion(77L, 99L, 5);
        when(bizQuestionMapper.selectBizQuestionByQuestionId(77L)).thenReturn(sharedQuestion);
        when(bizQuestionMapper.selectQuestionForUpdate(77L)).thenReturn(sharedQuestion);

        LessonDetailVo detail = typingLesson(100L, 77L, 12);
        service.saveLessonDetails(detail);

        ArgumentCaptor<List<BizLessonQuestion>> captor = ArgumentCaptor.forClass(List.class);
        verify(lessonQuestionMapper).batchInsert(captor.capture());
        assertEquals(Integer.valueOf(12), captor.getValue().get(0).getTypingDurationOverride());
        // 共享题原值保持不变：保存链不得调用题目更新。
        verify(bizQuestionMapper, never()).updateBizQuestion(any());
        assertEquals(Integer.valueOf(5), sharedQuestion.getTypingDuration());
        assertEquals(Integer.valueOf(12), detail.getQuestions().get(0).getTypingDuration());
    }

    @Test
    void omittedDurationKeepsPreviousCourseOverride()
    {
        loginTeacher();
        prepareExistingLesson(100L, 77L, 8);
        when(bizQuestionMapper.selectBizQuestionByQuestionId(77L)).thenReturn(typingQuestion(77L, 99L, 5));

        LessonDetailVo detail = typingLesson(100L, 77L, null);
        service.saveLessonDetails(detail);

        ArgumentCaptor<List<BizLessonQuestion>> captor = ArgumentCaptor.forClass(List.class);
        verify(lessonQuestionMapper).batchInsert(captor.capture());
        assertEquals(Integer.valueOf(8), captor.getValue().get(0).getTypingDurationOverride());
        assertEquals(Integer.valueOf(8), detail.getQuestions().get(0).getTypingDuration());
        verify(bizQuestionMapper, never()).updateBizQuestion(any());
    }

    @Test
    void unchangedQuestionDurationDoesNotCreateCourseOverride()
    {
        loginTeacher();
        prepareExistingLesson(100L, 77L, null);
        when(bizQuestionMapper.selectBizQuestionByQuestionId(77L)).thenReturn(typingQuestion(77L, 99L, 5));

        service.saveLessonDetails(typingLesson(100L, 77L, 5));

        ArgumentCaptor<List<BizLessonQuestion>> captor = ArgumentCaptor.forClass(List.class);
        verify(lessonQuestionMapper).batchInsert(captor.capture());
        assertNull(captor.getValue().get(0).getTypingDurationOverride());
        verify(bizQuestionMapper, never()).updateBizQuestion(any());
    }

    @Test
    void durationOutsideDesignerRangeIsRejected()
    {
        loginTeacher();
        prepareExistingLesson(100L, 77L, 8);
        when(bizQuestionMapper.selectBizQuestionByQuestionId(77L)).thenReturn(typingQuestion(77L, 99L, 5));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.saveLessonDetails(typingLesson(100L, 77L, 31)));

        assertEquals("课程打字时长必须为1至30分钟", error.getMessage());
        verify(lessonQuestionMapper, never()).batchInsert(any());
    }

    @Test
    void nonTypingQuestionDoesNotWriteTypingOverride()
    {
        loginTeacher();
        prepareExistingLesson(100L, 77L, 8);
        BizQuestion choiceQuestion = new BizQuestion();
        choiceQuestion.setQuestionId(77L);
        choiceQuestion.setQuestionType("choice");
        choiceQuestion.setCreatorId(99L);
        when(bizQuestionMapper.selectBizQuestionByQuestionId(77L)).thenReturn(choiceQuestion);

        LessonDetailVo detail = new LessonDetailVo();
        detail.setLessonId(100L);
        detail.setLessonTitle("共享选择题");
        detail.setGrade(8L);
        detail.setEntryYear("2025");
        detail.setSemester("1");
        detail.setShuffleMode(0);
        BizLessonQuestionDetailVo question = new BizLessonQuestionDetailVo();
        question.setQuestionId(77L);
        question.setQuestionType("choice");
        question.setQuestionScore(100L);
        question.setOrderNum(1L);
        detail.setQuestions(Collections.singletonList(question));

        service.saveLessonDetails(detail);

        ArgumentCaptor<List<BizLessonQuestion>> captor = ArgumentCaptor.forClass(List.class);
        verify(lessonQuestionMapper).batchInsert(captor.capture());
        assertEquals(null, captor.getValue().get(0).getTypingDurationOverride());
        verify(bizQuestionMapper, never()).updateBizQuestion(any());
    }

    private void prepareExistingLesson(Long lessonId, Long questionId, Integer previousOverride)
    {
        BizLesson existing = new BizLesson();
        existing.setLessonId(lessonId);
        existing.setCreatorId(8L);
        existing.setDeptId(10L);
        existing.setEntryYear("2025");
        existing.setGrade(8L);
        existing.setLessonNum(3);
        when(bizLessonMapper.selectBizLessonByLessonId(lessonId)).thenReturn(existing);
        when(bizLessonMapper.updateBizLesson(any())).thenReturn(1);
        when(lessonQuestionMapper.selectQuestionIdsByLessonId(lessonId))
                .thenReturn(Collections.singletonList(questionId));
        BizLessonQuestion previous = new BizLessonQuestion();
        previous.setLessonId(lessonId);
        previous.setQuestionId(questionId);
        previous.setTypingDurationOverride(previousOverride);
        when(lessonQuestionMapper.selectByLessonId(lessonId))
                .thenReturn(Collections.singletonList(previous));
        when(lessonAssignmentMapper.selectAssignmentsByLessonId(lessonId))
                .thenReturn(Collections.emptyList());
    }

    private LessonDetailVo typingLesson(Long lessonId, Long questionId, Integer duration)
    {
        LessonDetailVo detail = new LessonDetailVo();
        detail.setLessonId(lessonId);
        detail.setLessonTitle("共享打字题课程");
        detail.setGrade(8L);
        detail.setEntryYear("2025");
        detail.setSemester("1");
        detail.setShuffleMode(0);
        BizLessonQuestionDetailVo question = new BizLessonQuestionDetailVo();
        question.setQuestionId(questionId);
        question.setQuestionType("typing");
        question.setQuestionScore(100L);
        question.setOrderNum(1L);
        question.setTypingDuration(duration);
        detail.setQuestions(Collections.singletonList(question));
        return detail;
    }

    private BizQuestion typingQuestion(Long questionId, Long creatorId, Integer duration)
    {
        BizQuestion question = new BizQuestion();
        question.setQuestionId(questionId);
        question.setQuestionType("typing");
        question.setQuestionContent("共享原文");
        question.setCreatorId(creatorId);
        question.setTypingDuration(duration);
        return question;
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
