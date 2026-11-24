package com.ruoyi.business.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.Collections;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.business.domain.*;
import com.ruoyi.business.mapper.*;
import com.ruoyi.business.security.StudentSecurityService;
import com.ruoyi.business.service.*;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.framework.web.service.PermissionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableGlobalMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 使用真实方法权限代理、学生绑定服务和册页校验，拒绝时不得触碰文字存储。 */
class TextbookControllerPageTextTest
{
    private AnnotationConfigApplicationContext context;
    private TextbookController controller;
    private TextbookPageTextService text;
    private BizTextbookMapper catalog;
    private BizStudentMapper students;
    private BizLessonAssignmentMapper assignments;
    private BizLessonMapper lessons;

    @Configuration
    @EnableGlobalMethodSecurity(prePostEnabled = true)
    static class Config
    {
        @Bean TextbookController controller() { return new TextbookController(); }
        @Bean TextbookCatalogService catalogService() { return new TextbookCatalogService(); }
        @Bean TextbookStorageService storageService() { return mock(TextbookStorageService.class); }
        @Bean TextbookPdfService pdfService() { return mock(TextbookPdfService.class); }
        @Bean TextbookPageTextService pageTextService() { return mock(TextbookPageTextService.class); }
        @Bean TextbookStudentAccessService accessService() { return new TextbookStudentAccessService(); }
        @Bean(name = "ss") PermissionService permissionService() { return new PermissionService(); }
        @Bean(name = "studentSs") StudentSecurityService studentSecurityService() { return new StudentSecurityService(); }
        @Bean BizTextbookMapper textbookMapper() { return mock(BizTextbookMapper.class); }
        @Bean BizStudentMapper studentMapper() { return mock(BizStudentMapper.class); }
        @Bean BizLessonAssignmentMapper assignmentMapper() { return mock(BizLessonAssignmentMapper.class); }
        @Bean BizLessonMapper lessonMapper() { return mock(BizLessonMapper.class); }
    }

    @BeforeEach
    void setUp()
    {
        context = new AnnotationConfigApplicationContext(Config.class);
        controller = context.getBean(TextbookController.class);
        text = context.getBean(TextbookPageTextService.class);
        catalog = context.getBean(BizTextbookMapper.class);
        students = context.getBean(BizStudentMapper.class);
        assignments = context.getBean(BizLessonAssignmentMapper.class);
        lessons = context.getBean(BizLessonMapper.class);
        BizTextbookBook book = new BizTextbookBook();
        book.setBookId(6L);
        book.setBookCode("xxkj-7-0-2026");
        book.setTotalPages(20);
        when(catalog.selectBookById(6L)).thenReturn(book);
        BizTextbookPage page = new BizTextbookPage();
        page.setPageNo(12);
        when(catalog.selectPage(6L, 12)).thenReturn(page);
        ObjectNode data = new ObjectMapper().createObjectNode().put("schemaVersion", 1).put("pageNo", 12);
        when(text.read("xxkj-7-0-2026", page)).thenReturn(data);
        BizStudent student = new BizStudent();
        student.setEntryYear("2025");
        student.setClassCode("01");
        when(students.selectBizStudentByUserId(9001L)).thenReturn(student);
        when(assignments.selectCurrentLessonByClass("2025", "01", 103L)).thenReturn(252L);
        BizLesson lesson = new BizLesson();
        lesson.setDeptId(103L);
        lesson.setTextbookBookId(6L);
        when(lessons.selectBizLessonByLessonId(252L)).thenReturn(lesson);
    }

    @AfterEach
    void tearDown()
    {
        SecurityContextHolder.clearContext();
        context.close();
    }

    private void login(String roleKey)
    {
        SysUser user = new SysUser();
        SysRole role = new SysRole();
        role.setRoleKey(roleKey);
        user.setRoles(Collections.singletonList(role));
        LoginUser login = new LoginUser(9001L, 103L, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(login, null, Collections.emptyList()));
    }

    @Test
    void staffRolesCanReadAndHttpRouteReturnsPrivateAjaxData() throws Exception
    {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
        for (String role : new String[] {"teacher", "researcher", "admin"})
        {
            login(role);
            mvc.perform(get("/business/textbook/books/6/pages/12/text"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.schemaVersion").value(1))
                    .andExpect(jsonPath("$.data.pageNo").value(12))
                    .andExpect(header().string("Cache-Control", "private, no-store"))
                    .andExpect(header().string("Vary", "Authorization"));
        }
        verifyNoInteractions(students, assignments, lessons);
    }

    @Test
    void currentBoundStudentAndLegacyStudentWithoutRoleMayRead()
    {
        for (String role : new String[] {"student", "legacy"})
        {
            login(role);
            assertEquals(200, controller.pageText(6L, 12, new MockHttpServletResponse()).get("code"));
        }
        verify(text, times(2)).read(eq("xxkj-7-0-2026"), any(BizTextbookPage.class));
    }

    @Test
    void studentCannotSwitchBookOrReadAnotherSchoolsLesson()
    {
        login("student");
        assertThrows(ServiceException.class, () -> controller.pageText(7L, 12, new MockHttpServletResponse()));
        BizLesson otherSchool = new BizLesson();
        otherSchool.setDeptId(999L);
        otherSchool.setTextbookBookId(6L);
        when(lessons.selectBizLessonByLessonId(252L)).thenReturn(otherSchool);
        assertThrows(ServiceException.class, () -> controller.pageText(6L, 12, new MockHttpServletResponse()));
        verifyNoInteractions(catalog, text);
    }

    @Test
    void studentWithoutCurrentLessonIsRejectedBeforeCatalogAndStorage()
    {
        login("student");
        when(assignments.selectCurrentLessonByClass("2025", "01", 103L)).thenReturn(null);
        assertThrows(ServiceException.class, () -> controller.pageText(6L, 12, new MockHttpServletResponse()));
        verifyNoInteractions(catalog, text);
    }

    @Test
    void anonymousAndUnrelatedRoleCannotReachTextService()
    {
        assertThrows(AuthenticationCredentialsNotFoundException.class,
                () -> controller.pageText(6L, 12, new MockHttpServletResponse()));
        login("visitor");
        when(students.selectBizStudentByUserId(9001L)).thenReturn(null);
        assertThrows(AccessDeniedException.class,
                () -> controller.pageText(6L, 12, new MockHttpServletResponse()));
        verifyNoInteractions(catalog, text, assignments);
    }

    @Test
    void unpublishedBookOutOfBoundsAndMissingPageAreRejectedBeforeText()
    {
        login("teacher");
        assertThrows(ServiceException.class, () -> controller.pageText(6L, 0, new MockHttpServletResponse()));
        assertThrows(ServiceException.class, () -> controller.pageText(6L, 21, new MockHttpServletResponse()));
        assertThrows(ServiceException.class, () -> controller.pageText(6L, 13, new MockHttpServletResponse()));
        when(catalog.selectBookById(6L)).thenReturn(null);
        assertThrows(ServiceException.class, () -> controller.pageText(6L, 12, new MockHttpServletResponse()));
        verifyNoInteractions(text);
    }
}
