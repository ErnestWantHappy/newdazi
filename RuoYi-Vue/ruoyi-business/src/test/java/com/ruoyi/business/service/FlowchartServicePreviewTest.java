package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.util.Map;
import java.util.Collections;
import java.util.Arrays;
import java.util.HashSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.framework.web.service.PermissionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.domain.FlowchartQuestionConfig;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.BizStudentAnswerMapper;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.mapper.FlowchartMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;

class FlowchartServicePreviewTest {
    private BizStudentMapper students;

    @BeforeEach
    void setUp() {
        students = mock(BizStudentMapper.class);
        login(20L, "teacher");
    }

    @AfterEach
    void clearLogin() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(strings = {"teacher", "researcher", "admin"})
    void publicQuestionPreviewShouldReturnReadOnlyDiagramsForStaff(String role) {
        login(20L, role);
        FlowchartMapper flowchartMapper = mock(FlowchartMapper.class);
        BizQuestionMapper questionMapper = mock(BizQuestionMapper.class);
        FlowchartService service = newService(flowchartMapper, questionMapper);
        BizQuestion question = flowchartQuestion("Y", 10L);
        FlowchartQuestionConfig config = new FlowchartQuestionConfig();
        config.setStarterJson(singleNodeJson("starter"));
        config.setAnswerJson(singleNodeJson("answer"));
        config.setRulesJson("[{\"ruleId\":\"hidden\"}]");
        config.setPermissionsJson("{\"allowAddNode\":true}");
        config.setConfigRevision(7);
        config.setSchemaVersion("1.0");
        when(questionMapper.selectBizQuestionByQuestionId(1L)).thenReturn(question);
        when(flowchartMapper.selectQuestionConfig(1L)).thenReturn(config);

        Map<String, Object> preview = service.teacherPreview(1L, 20L, false);

        assertEquals(1L, preview.get("questionId"));
        assertEquals(config.getStarterJson(), preview.get("starterJson"));
        assertEquals(true, preview.get("configReady"));
        assertEquals(config.getAnswerJson(), preview.get("answerJson"));
        assertEquals(new HashSet<>(Arrays.asList("questionId", "schemaVersion", "starterJson", "answerJson", "configReady")),
                preview.keySet());
        assertFalse(preview.containsKey("rulesJson"));
        assertFalse(preview.containsKey("permissionsJson"));
        assertFalse(preview.containsKey("configRevision"));
    }

    @Test
    void previewShouldAllowEmptyAnswer() {
        FlowchartMapper flowchartMapper = mock(FlowchartMapper.class);
        BizQuestionMapper questionMapper = mock(BizQuestionMapper.class);
        FlowchartService service = newService(flowchartMapper, questionMapper);
        FlowchartQuestionConfig config = new FlowchartQuestionConfig();
        config.setStarterJson(singleNodeJson("starter"));
        config.setAnswerJson("{\"schemaVersion\":\"1.0\",\"nodes\":[],\"edges\":[]}");
        when(questionMapper.selectBizQuestionByQuestionId(1L)).thenReturn(flowchartQuestion("Y", 10L));
        when(flowchartMapper.selectQuestionConfig(1L)).thenReturn(config);

        Map<String, Object> preview = service.teacherPreview(1L, 20L, false);

        assertEquals(true, preview.get("configReady"));
        assertEquals(config.getAnswerJson(), preview.get("answerJson"));
    }

    @Test
    void privateQuestionPreviewShouldRejectAnotherTeacher() {
        FlowchartMapper flowchartMapper = mock(FlowchartMapper.class);
        BizQuestionMapper questionMapper = mock(BizQuestionMapper.class);
        FlowchartService service = newService(flowchartMapper, questionMapper);
        when(questionMapper.selectBizQuestionByQuestionId(1L)).thenReturn(flowchartQuestion("N", 10L));

        assertThrows(ServiceException.class, () -> service.teacherPreview(1L, 20L, false));
        verify(flowchartMapper, never()).selectQuestionConfig(1L);
    }

    @Test
    void privateQuestionOwnerShouldReadAnswer() {
        FlowchartMapper mapper = mock(FlowchartMapper.class);
        BizQuestionMapper questions = mock(BizQuestionMapper.class);
        FlowchartService service = newService(mapper, questions);
        when(questions.selectBizQuestionByQuestionId(1L)).thenReturn(flowchartQuestion("N", 20L));
        FlowchartQuestionConfig config = new FlowchartQuestionConfig();
        config.setAnswerJson(singleNodeJson("private-answer"));
        when(mapper.selectQuestionConfig(1L)).thenReturn(config);

        assertEquals(config.getAnswerJson(), service.teacherPreview(1L, 20L, false).get("answerJson"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"student", "", "unrelated"})
    void publicQuestionPreviewShouldRejectStudentsAndNonStaff(String role) {
        login(20L, role);
        FlowchartMapper mapper = mock(FlowchartMapper.class);
        BizQuestionMapper questions = mock(BizQuestionMapper.class);
        FlowchartService service = newService(mapper, questions);
        // 公开题也不能替代教师身份；学生角色即使拿到查询权限仍应被服务端拒绝。
        when(questions.selectBizQuestionByQuestionId(1L)).thenReturn(flowchartQuestion("Y", 20L));

        assertThrows(ServiceException.class, () -> service.teacherPreview(1L, 20L, false));
        verify(mapper, never()).selectQuestionConfig(1L);
    }

    @Test
    void anonymousPreviewShouldRejectBeforeReadingConfig() {
        SecurityContextHolder.clearContext();
        FlowchartMapper mapper = mock(FlowchartMapper.class);
        FlowchartService service = newService(mapper, mock(BizQuestionMapper.class));

        assertThrows(ServiceException.class, () -> service.teacherPreview(1L, null, false));
        verify(mapper, never()).selectQuestionConfig(1L);
    }

    @Test
    void publicQuestionPreviewShouldNotGrantEditingAccess() {
        FlowchartMapper mapper = mock(FlowchartMapper.class);
        BizQuestionMapper questions = mock(BizQuestionMapper.class);
        FlowchartService service = newService(mapper, questions);
        when(questions.selectBizQuestionByQuestionId(1L)).thenReturn(flowchartQuestion("Y", 10L));

        service.teacherPreview(1L, 20L, false);
        assertThrows(ServiceException.class, () -> service.teacherConfig(1L, 20L, false));
        assertThrows(ServiceException.class, () -> service.saveTeacherConfig(
                1L, new FlowchartQuestionConfig(), 20L, false, "other-teacher"));
        verify(mapper, never()).insertQuestionConfig(org.mockito.ArgumentMatchers.any());
        verify(mapper, never()).updateQuestionConfig(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void missingConfigShouldReturnNoAnswerAndNotReady() {
        FlowchartMapper mapper = mock(FlowchartMapper.class);
        BizQuestionMapper questions = mock(BizQuestionMapper.class);
        FlowchartService service = newService(mapper, questions);
        when(questions.selectBizQuestionByQuestionId(1L)).thenReturn(flowchartQuestion("1", 10L));

        Map<String, Object> preview = service.teacherPreview(1L, 20L, false);

        assertNull(preview.get("answerJson"));
        assertEquals(false, preview.get("configReady"));
    }

    @Test
    void gradingSubmissionShouldUseCrossSchoolAwareLessonClassAccess() {
        FlowchartMapper flowchartMapper = mock(FlowchartMapper.class);
        BizStudentMapper studentMapper = mock(BizStudentMapper.class);
        GuideSheetAccessService accessService = mock(GuideSheetAccessService.class);
        BizStudent student = new BizStudent();
        student.setStudentId(30L);
        student.setEntryYear("2025");
        student.setClassCode("1");
        when(studentMapper.selectBizStudentByStudentId(30L)).thenReturn(student);
        when(accessService.requireViewableLessonClassDept(372L, "2025", "1")).thenReturn(169L);
        FlowchartService service = new FlowchartService(flowchartMapper, mock(BizQuestionMapper.class), studentMapper,
                mock(BizLessonAssignmentMapper.class), mock(BizLessonQuestionMapper.class),
                mock(BizStudentAnswerMapper.class), accessService, mock(FlowchartDocumentService.class),
                mock(FlowchartStructureCheckService.class), mock(ClassroomTaskStateService.class));

        assertThrows(ServiceException.class, () -> service.gradingSubmission(372L, 2012L, 30L, 1));

        verify(accessService).requireViewableLessonClassDept(372L, "2025", "1");
        verify(accessService, never()).assertCanViewLessonClass(372L, "2025", "1");
    }

    @Test
    void shouldSaveBothEmptyDiagramsAndDiscardOldRules() {
        FlowchartMapper mapper = mock(FlowchartMapper.class);
        BizQuestionMapper questions = mock(BizQuestionMapper.class);
        ObjectMapper json = new ObjectMapper();
        FlowchartDocumentService documents = new FlowchartDocumentService(json);
        FlowchartService service = new FlowchartService(mapper, questions, mock(BizStudentMapper.class),
                mock(BizLessonAssignmentMapper.class), mock(BizLessonQuestionMapper.class),
                mock(BizStudentAnswerMapper.class), mock(GuideSheetAccessService.class), documents,
                new FlowchartStructureCheckService(json, documents), mock(ClassroomTaskStateService.class));
        when(questions.selectBizQuestionByQuestionId(1L)).thenReturn(flowchartQuestion("N", 10L));
        FlowchartQuestionConfig request = new FlowchartQuestionConfig();
        request.setRulesJson("[{\"expectedNodeId\":\"removed\"}]");
        service.saveTeacherConfig(1L, request, 10L, false, "teacher");
        verify(mapper).insertQuestionConfig(org.mockito.ArgumentMatchers.argThat(config ->
                "[]".equals(config.getRulesJson())
                && documents.readDocument(config.getStarterJson()).path("nodes").isEmpty()
                && documents.readDocument(config.getAnswerJson()).path("nodes").isEmpty()));
    }

    private FlowchartService newService(FlowchartMapper flowchartMapper, BizQuestionMapper questionMapper) {
        FlowchartService service = new FlowchartService(flowchartMapper, questionMapper, students,
                mock(BizLessonAssignmentMapper.class), mock(BizLessonQuestionMapper.class),
                mock(BizStudentAnswerMapper.class), mock(GuideSheetAccessService.class),
                new FlowchartDocumentService(new ObjectMapper()), mock(FlowchartStructureCheckService.class),
                mock(ClassroomTaskStateService.class));
        ReflectionTestUtils.setField(service, "permissionService", newPermissionService());
        return service;
    }

    private PermissionService newPermissionService() {
        PermissionService permissionService = mock(PermissionService.class);
        when(permissionService.hasAnyRoles(org.mockito.ArgumentMatchers.anyString())).thenAnswer(invocation -> {
            // 显式按 Object 取值；直接传 getArgument(0) 会选中 char[] 重载而类型转换失败。
            String required = String.valueOf((Object) invocation.getArgument(0));
            LoginUser loginUser = SecurityUtils.getLoginUser();
            if (loginUser == null || loginUser.getUser().getRoles() == null) return false;
            for (SysRole role : loginUser.getUser().getRoles()) {
                if (role.getRoleKey() != null && java.util.Arrays.stream(required.split(","))
                        .anyMatch(role.getRoleKey()::equals)) return true;
            }
            return false;
        });
        return permissionService;
    }

    private void login(Long userId, String roleKey) {
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setUserName("preview-user");
        SysRole role = new SysRole();
        role.setRoleKey(roleKey);
        user.setRoles(Collections.singletonList(role));
        LoginUser loginUser = new LoginUser(userId, 1L, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, Collections.emptyList()));
    }

    private String singleNodeJson(String id) {
        return "{\"nodes\":[{\"id\":\"" + id
                + "\",\"type\":\"process\",\"x\":100,\"y\":100,\"text\":\"\"}],\"edges\":[]}";
    }

    private BizQuestion flowchartQuestion(String isPublic, Long creatorId) {
        BizQuestion question = new BizQuestion();
        question.setQuestionType("practical");
        question.setPracticalMode("FLOWCHART");
        question.setIsPublic(isPublic);
        question.setCreatorId(creatorId);
        return question;
    }
}
