package com.ruoyi.business.interceptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.service.ClassroomGuardService;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.framework.web.service.PermissionService;

class ClassroomSeatGuardInterceptorTest
{
    private ClassroomSeatGuardInterceptor interceptor;
    private ClassroomGuardService classroomGuardService;
    private BizStudentMapper bizStudentMapper;
    private PermissionService permissionService;

    @BeforeEach
    void setUp()
    {
        interceptor = new ClassroomSeatGuardInterceptor();
        classroomGuardService = mock(ClassroomGuardService.class);
        bizStudentMapper = mock(BizStudentMapper.class);
        permissionService = mock(PermissionService.class);
        ReflectionTestUtils.setField(interceptor, "classroomGuardService", classroomGuardService);
        ReflectionTestUtils.setField(interceptor, "bizStudentMapper", bizStudentMapper);
        ReflectionTestUtils.setField(interceptor, "permissionService", permissionService);
    }

    @AfterEach
    void tearDown()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void optionsAndAnonymousRequestsPassWithoutCheckingGuard()
    {
        MockHttpServletRequest options = new MockHttpServletRequest("OPTIONS", "/business/python-practice/student/overview");
        assertTrue(interceptor.preHandle(options, new MockHttpServletResponse(), new Object()));

        MockHttpServletRequest anon = new MockHttpServletRequest("GET", "/business/python-practice/student/overview");
        assertTrue(interceptor.preHandle(anon, new MockHttpServletResponse(), new Object()));
        verify(classroomGuardService, never()).assertCurrentLessonAllowed(any(), anyString(), anyString());
    }

    @Test
    void staffAndNonStudentAccountsPassWithoutCheckingGuard()
    {
        loginUser(10L, false, "teacher");
        when(permissionService.hasAnyRoles("admin,teacher,researcher")).thenReturn(true);
        MockHttpServletRequest teacherReq = new MockHttpServletRequest("GET", "/business/textbook/page/5/1");
        assertTrue(interceptor.preHandle(teacherReq, new MockHttpServletResponse(), new Object()));

        loginUser(11L, true, null);
        assertTrue(interceptor.preHandle(teacherReq, new MockHttpServletResponse(), new Object()));

        loginUser(12L, false, null);
        when(permissionService.hasAnyRoles("admin,teacher,researcher")).thenReturn(false);
        when(bizStudentMapper.selectBizStudentByUserId(12L)).thenReturn(null);
        assertTrue(interceptor.preHandle(teacherReq, new MockHttpServletResponse(), new Object()));

        verify(classroomGuardService, never()).assertCurrentLessonAllowed(any(), anyString(), anyString());
    }

    @Test
    void blockedStudentIsRejectedWith423AcrossSubModules()
    {
        BizStudent student = student(20L);
        loginUser(20L, false, "student");
        when(permissionService.hasAnyRoles("admin,teacher,researcher")).thenReturn(false);
        when(bizStudentMapper.selectBizStudentByUserId(20L)).thenReturn(student);

        doThrow(new ServiceException("当前账号与本节课确认的机位不一致", 423))
                .when(classroomGuardService).assertCurrentLessonAllowed(student, "READ", "Python练习");
        ServiceException pythonEx = assertThrows(ServiceException.class, () -> interceptor.preHandle(
                new MockHttpServletRequest("GET", "/business/python-practice/student/overview"),
                new MockHttpServletResponse(), new Object()));
        assertEquals(Integer.valueOf(423), pythonEx.getCode());

        doThrow(new ServiceException("当前账号与本节课确认的机位不一致", 423))
                .when(classroomGuardService).assertCurrentLessonAllowed(student, "SUBMIT", "拓展课");
        ServiceException extEx = assertThrows(ServiceException.class, () -> interceptor.preHandle(
                new MockHttpServletRequest("POST", "/business/extension/student/space"),
                new MockHttpServletResponse(), new Object()));
        assertEquals(Integer.valueOf(423), extEx.getCode());

        doThrow(new ServiceException("当前账号与本节课确认的机位不一致", 423))
                .when(classroomGuardService).assertCurrentLessonAllowed(student, "READ", "电子教材");
        ServiceException bookEx = assertThrows(ServiceException.class, () -> interceptor.preHandle(
                new MockHttpServletRequest("GET", "/business/textbook/page/5/1"),
                new MockHttpServletResponse(), new Object()));
        assertEquals(Integer.valueOf(423), bookEx.getCode());
    }

    @Test
    void allowedStudentPassesSubModuleCheck()
    {
        BizStudent student = student(21L);
        loginUser(21L, false, "student");
        when(permissionService.hasAnyRoles("admin,teacher,researcher")).thenReturn(false);
        when(bizStudentMapper.selectBizStudentByUserId(21L)).thenReturn(student);
        doNothing().when(classroomGuardService).assertCurrentLessonAllowed(student, "READ", "物联实验");

        assertTrue(interceptor.preHandle(
                new MockHttpServletRequest("GET", "/business/iot/student/overview"),
                new MockHttpServletResponse(), new Object()));
        verify(classroomGuardService).assertCurrentLessonAllowed(student, "READ", "物联实验");
    }

    private static BizStudent student(Long userId)
    {
        BizStudent student = new BizStudent();
        student.setStudentId(100L);
        student.setUserId(userId);
        student.setDeptId(9L);
        student.setEntryYear("2025");
        student.setClassCode("1");
        return student;
    }

    private static void loginUser(Long userId, boolean admin, String roleKey)
    {
        SysUser user = new SysUser();
        user.setUserId(admin ? 1L : userId);
        user.setDeptId(9L);
        if (roleKey != null)
        {
            SysRole role = new SysRole();
            role.setRoleKey(roleKey);
            user.setRoles(Collections.singletonList(role));
        }
        LoginUser login = new LoginUser(user.getUserId(), 9L, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(login, null, Collections.emptyList()));
    }
}
