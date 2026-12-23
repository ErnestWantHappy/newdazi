package com.ruoyi.business.service;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import com.ruoyi.business.domain.BizLesson;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.domain.BizStudentAnswer;
import com.ruoyi.business.domain.CountyExamAnswer;
import com.ruoyi.business.mapper.BizLessonMapper;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.BizStudentAnswerMapper;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.mapper.BizTeacherClassMapper;
import com.ruoyi.business.mapper.CountyExamAnswerMapper;
import com.ruoyi.business.mapper.ResourceAccessMapper;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResourceAccessServiceTest
{
    @Mock private ResourceAccessMapper resourceAccessMapper;
    @Mock private BizStudentAnswerMapper studentAnswerMapper;
    @Mock private CountyExamAnswerMapper countyAnswerMapper;
    @Mock private BizQuestionMapper questionMapper;
    @Mock private BizStudentMapper studentMapper;
    @Mock private BizTeacherClassMapper teacherClassMapper;
    @Mock private BizLessonMapper lessonMapper;
    @Mock private DataLabAccessService dataLabAccessService;
    @Mock private ClassroomGuardService classroomGuardService;

    @InjectMocks
    private ResourceAccessService service;

    @AfterEach
    void clearSecurityContext()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void dataLabResourcesCannotFallThroughToGenericResourcePermissions()
    {
        login(1L, 10L);
        org.mockito.Mockito.doThrow(new ServiceException("无权访问")).when(dataLabAccessService).chart(any());
        assertThrows(ServiceException.class, () -> service.assertCanRead("/profile/datalab/charts/a.png"));
        assertThrows(ServiceException.class, () -> service.assertCanRead("/profile/datalab/excel/a.xlsx"));
        org.mockito.Mockito.verifyNoInteractions(resourceAccessMapper);
    }

    @Test
    void anonymousResourceReadIsRejected()
    {
        assertThrows(ServiceException.class,
                () -> service.assertCanRead("/profile/upload/2026/07/a.docx"));
    }

    @Test
    void studentMayReadOwnAnswerButNotClassmateAnswer()
    {
        login(20L, 10L);
        String path = "/profile/upload/student-answer/a.docx";
        BizStudentAnswer answer = answer(30L, 5L);
        when(resourceAccessMapper.selectAnswerIdByAnswerText(path)).thenReturn(8L);
        when(studentAnswerMapper.selectById(8L)).thenReturn(answer);
        when(studentMapper.selectBizStudentByUserId(20L)).thenReturn(student(30L, 10L, "2025", "1"));

        assertEquals(path, service.assertCanRead(path));

        when(studentMapper.selectBizStudentByUserId(20L)).thenReturn(student(31L, 10L, "2025", "1"));
        when(studentMapper.selectBizStudentByStudentId(30L)).thenReturn(student(30L, 10L, "2025", "1"));
        BizLesson lesson = new BizLesson();
        lesson.setLessonId(5L);
        lesson.setDeptId(10L);
        when(lessonMapper.selectBizLessonByLessonId(5L)).thenReturn(lesson);

        assertThrows(ServiceException.class, () -> service.assertCanRead(path));
    }

    @Test
    void teacherMayReadOnlyManagedClassAnswer()
    {
        login(40L, 10L);
        String path = "/profile/upload/student-answer/b.docx";
        when(resourceAccessMapper.selectAnswerIdByAnswerText(path)).thenReturn(9L);
        when(studentAnswerMapper.selectById(9L)).thenReturn(answer(30L, 5L));
        when(studentMapper.selectBizStudentByStudentId(30L)).thenReturn(student(30L, 10L, "2025", "2"));
        BizLesson lesson = new BizLesson();
        lesson.setLessonId(5L);
        lesson.setDeptId(10L);
        when(lessonMapper.selectBizLessonByLessonId(5L)).thenReturn(lesson);
        when(teacherClassMapper.checkTeacherClassExists(any())).thenReturn(1);

        assertEquals(path, service.assertCanRead(path));

        when(teacherClassMapper.checkTeacherClassExists(any())).thenReturn(0);
        assertThrows(ServiceException.class, () -> service.assertCanRead(path));
    }

    @Test
    void countyAnswerIsVisibleToAssignedGraderOnly()
    {
        login(50L, 10L);
        String path = "/profile/upload/county-exam/random.docx";
        CountyExamAnswer answer = new CountyExamAnswer();
        answer.setAnswerId(12L);
        answer.setStudentId(30L);
        answer.setGraderId(50L);
        when(resourceAccessMapper.selectCountyAnswerIdByResource(path)).thenReturn(12L);
        when(countyAnswerMapper.selectById(12L)).thenReturn(answer);
        when(resourceAccessMapper.countCountyAnswerForActiveGrader(12L, 50L)).thenReturn(1);

        assertEquals(path, service.assertCanRead(path));

        when(resourceAccessMapper.countCountyAnswerForActiveGrader(12L, 50L)).thenReturn(0);
        assertThrows(ServiceException.class, () -> service.assertCanRead(path));

        answer.setGraderId(51L);
        assertThrows(ServiceException.class, () -> service.assertCanRead(path));
    }

    @Test
    void privateQuestionMaterialRequiresCurrentStudentLesson()
    {
        login(20L, 10L);
        String path = "/profile/upload/question/private.docx";
        BizQuestion question = new BizQuestion();
        question.setQuestionId(7L);
        question.setIsPublic("N");
        question.setCreatorId(40L);
        when(resourceAccessMapper.selectQuestionIdByResource(path)).thenReturn(7L);
        when(questionMapper.selectBizQuestionByQuestionId(7L)).thenReturn(question);
        when(studentMapper.selectBizStudentByUserId(20L)).thenReturn(student(30L, 10L, "2025", "1"));
        when(resourceAccessMapper.countCurrentLessonQuestionForStudent(30L, 7L)).thenReturn(1);

        assertEquals(path, service.assertCanRead(path));

        when(resourceAccessMapper.countCurrentLessonQuestionForStudent(30L, 7L)).thenReturn(0);
        assertThrows(ServiceException.class, () -> service.assertCanRead(path));
    }

    @Test
    void genericUploadFallsBackToQuestionOwnerInsteadOfAllTeachers()
    {
        String path = "/profile/upload/reference/answer.docx";
        // 这两次查询在管理员、创建者与普通教师分支都会先执行，必须桩成空返回，按默认空 Map 会被当成豁免附件归属。
        when(resourceAccessMapper.selectCountyAnswerIdByResource(path)).thenReturn(null);
        when(resourceAccessMapper.selectExemptionAttachmentOwner(path)).thenReturn(null);
        java.util.Map<String, Object> owner = new java.util.HashMap<>();
        owner.put("questionId", 7L);
        owner.put("creatorId", 40L);
        when(resourceAccessMapper.selectQuestionOwnerByResource(path)).thenReturn(owner);

        // 题目创建者本人可以读取
        login(40L, 10L);
        assertEquals(path, service.assertCanRead(path));

        // 其他学校的教师、学生都不能凭“是教师”放行
        BizQuestion privateQuestion = new BizQuestion();
        privateQuestion.setQuestionId(7L);
        privateQuestion.setIsPublic("N");
        privateQuestion.setCreatorId(40L);
        login(20L, 10L);
        when(questionMapper.selectBizQuestionByQuestionId(7L)).thenReturn(privateQuestion);
        when(studentMapper.selectBizStudentByUserId(20L)).thenReturn(null);
        assertThrows(ServiceException.class, () -> service.assertCanRead(path));
    }

    @Test
    void unownedGenericUploadIsOnlyReadableByAdmin()
    {
        String path = "/profile/upload/2026/07/orphan.docx";
        login(20L, 10L);
        assertThrows(ServiceException.class, () -> service.assertCanRead(path));
    }

    @Test
    void guideSheetFilesCannotBypassDedicatedEndpoint()
    {
        login(40L, 10L);
        assertThrows(ServiceException.class,
                () -> service.assertCanRead("/profile/upload/guide-sheet/7/work.docx"));
    }

    @Test
    void paperPendingFilesCannotUseGenericResourceEndpoint()
    {
        login(1L, 10L);
        assertThrows(ServiceException.class,
                () -> service.assertCanRead("/profile/upload/student-answer-artifact/paper-pending/abc/original.pdf"));
    }

    @Test
    void resourceOwnershipTakesMaxAcrossIndexedBranches()
    {
        login(20L, 10L);
        String path = "/profile/upload/student-answer/multi.docx";
        when(resourceAccessMapper.selectAnswerIdByAnswerText(path)).thenReturn(8L);
        when(resourceAccessMapper.selectAnswerIdByPreviewPath(path)).thenReturn(10L);
        when(resourceAccessMapper.selectAttachmentAnswerIdByResourcePath(path)).thenReturn(9L);
        when(studentAnswerMapper.selectById(10L)).thenReturn(answer(30L, 5L));
        when(studentMapper.selectBizStudentByUserId(20L)).thenReturn(student(30L, 10L, "2025", "1"));

        assertEquals(path, service.assertCanRead(path));
        org.mockito.Mockito.verify(resourceAccessMapper, org.mockito.Mockito.never())
                .selectStudentAnswerIdByResourceJson(path);
    }

    @Test
    void resourceOwnershipFallsBackToJsonOnlyWhenIndexedBranchesMiss()
    {
        login(20L, 10L);
        String path = "/profile/upload/student-answer/pages/page-2.jpg";
        when(resourceAccessMapper.selectExemptionAttachmentOwner(path)).thenReturn(null);
        when(resourceAccessMapper.selectStudentAnswerIdByResourceJson(path)).thenReturn(11L);
        when(studentAnswerMapper.selectById(11L)).thenReturn(answer(30L, 5L));
        when(studentMapper.selectBizStudentByUserId(20L)).thenReturn(student(30L, 10L, "2025", "1"));

        assertEquals(path, service.assertCanRead(path));
    }

    @Test
    void normalizedPageImageUsesAttachmentPrimaryKeyFastPathWithoutFullJsonScan()
    {
        login(20L, 10L);
        String path = "/profile/upload/student-answer-artifact/abc/2026/12/17/normalized-v1/"
                + "deadbeef-attachment-98765-page-jpeg-v4/page-001.jpg";
        when(resourceAccessMapper.selectExemptionAttachmentOwner(path)).thenReturn(null);
        when(resourceAccessMapper.selectStudentAnswerIdByAttachmentAndResourceJson(98765L, path))
                .thenReturn(11L);
        when(studentAnswerMapper.selectById(11L)).thenReturn(answer(30L, 5L));
        when(studentMapper.selectBizStudentByUserId(20L)).thenReturn(student(30L, 10L, "2025", "1"));

        assertEquals(path, service.assertCanRead(path));
        org.mockito.Mockito.verify(resourceAccessMapper, org.mockito.Mockito.never())
                .selectStudentAnswerIdByResourceJson(any());

        when(studentMapper.selectBizStudentByUserId(20L)).thenReturn(student(31L, 10L, "2025", "1"));
        when(studentMapper.selectBizStudentByStudentId(30L)).thenReturn(student(30L, 10L, "2025", "1"));
        BizLesson lesson = new BizLesson();
        lesson.setLessonId(5L);
        lesson.setDeptId(10L);
        when(lessonMapper.selectBizLessonByLessonId(5L)).thenReturn(lesson);

        assertThrows(ServiceException.class, () -> service.assertCanRead(path));
    }

    @Test
    void normalizedPageImageFallsBackToFullJsonScanWhenAttachmentFastPathMisses()
    {
        login(20L, 10L);
        String path = "/profile/upload/student-answer-artifact/abc/2026/12/17/normalized-v1/"
                + "deadbeef-attachment-98765-page-jpeg-v4/page-002.jpg";
        when(resourceAccessMapper.selectExemptionAttachmentOwner(path)).thenReturn(null);
        when(resourceAccessMapper.selectStudentAnswerIdByAttachmentAndResourceJson(98765L, path))
                .thenReturn(null);
        when(resourceAccessMapper.selectStudentAnswerIdByResourceJson(path)).thenReturn(12L);
        when(studentAnswerMapper.selectById(12L)).thenReturn(answer(30L, 5L));
        when(studentMapper.selectBizStudentByUserId(20L)).thenReturn(student(30L, 10L, "2025", "1"));

        assertEquals(path, service.assertCanRead(path));
        org.mockito.Mockito.verify(resourceAccessMapper).selectStudentAnswerIdByAttachmentAndResourceJson(98765L, path);
        org.mockito.Mockito.verify(resourceAccessMapper).selectStudentAnswerIdByResourceJson(path);
    }

    @Test
    void researchActivityImageIsReadableByTeacherAndResearcher()
    {
        String path = "/profile/upload/research-activity/images/2026/10/12/photo.png";

        loginWithRoles(1885L, 108L, "teacher");
        assertEquals(path, service.assertCanRead(path));

        loginWithRoles(554L, 100L, "teacher", "researcher");
        assertEquals(path, service.assertCanRead(path));

        // 学生和其它无业务归属文件一样不能凭“已登录”读取教研图片。
        login(20L, 10L);
        assertThrows(ServiceException.class, () -> service.assertCanRead(path));
    }

    @Test
    void avatarIsReadableByAnyAuthenticatedUser()
    {
        String path = "/profile/avatar/2026/05/29/avatar.png";
        login(1885L, 108L);
        assertEquals(path, service.assertCanRead(path));

        login(20L, 10L);
        assertEquals(path, service.assertCanRead(path));
    }

    @Test
    void questionMaterialSkipsStudentAnswerJsonFallback()
    {
        login(20L, 10L);
        for (String path : Arrays.asList(
                "/profile/upload/2026/12/07/index.html",
                "/profile/upload/2026/12/07/figure.png"))
        {
            BizQuestion question = new BizQuestion();
            question.setQuestionId(77L);
            question.setIsPublic("Y");
            question.setCreatorId(40L);
            when(resourceAccessMapper.selectQuestionIdByResource(path)).thenReturn(77L);
            when(questionMapper.selectBizQuestionByQuestionId(77L)).thenReturn(question);

            assertEquals(path, service.assertCanRead(path));
        }
        org.mockito.Mockito.verify(resourceAccessMapper, org.mockito.Mockito.never())
                .selectStudentAnswerIdByResourceJson(any());
    }

    @Test
    void nonImageUnownedUploadSkipsJsonFallback()
    {
        login(20L, 10L);
        String path = "/profile/upload/2026/07/orphan.docx";
        assertThrows(ServiceException.class, () -> service.assertCanRead(path));
        org.mockito.Mockito.verify(resourceAccessMapper, org.mockito.Mockito.never())
                .selectStudentAnswerIdByResourceJson(any());
    }

    private void loginWithRoles(Long userId, Long deptId, String... roleKeys)
    {
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setDeptId(deptId);
        List<SysRole> roles = Arrays.stream(roleKeys).map(key -> {
            SysRole role = new SysRole();
            role.setRoleKey(key);
            return role;
        }).collect(Collectors.toList());
        user.setRoles(roles);
        LoginUser loginUser = new LoginUser(userId, deptId, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, Collections.emptyList()));
    }

    private void login(Long userId, Long deptId)
    {
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setDeptId(deptId);
        LoginUser loginUser = new LoginUser(userId, deptId, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, Collections.emptyList()));
    }

    private BizStudentAnswer answer(Long studentId, Long lessonId)
    {
        BizStudentAnswer answer = new BizStudentAnswer();
        answer.setStudentId(studentId);
        answer.setLessonId(lessonId);
        return answer;
    }

    private BizStudent student(Long studentId, Long deptId, String entryYear, String classCode)
    {
        BizStudent student = new BizStudent();
        student.setStudentId(studentId);
        student.setDeptId(deptId);
        student.setEntryYear(entryYear);
        student.setClassCode(classCode);
        return student;
    }
}
