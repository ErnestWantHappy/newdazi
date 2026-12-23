package com.ruoyi.web.controller.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.service.ClassroomGuardService;
import com.ruoyi.business.service.PasswordSecurityService;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.framework.web.service.PermissionService;
import com.ruoyi.framework.web.service.TokenService;
import com.ruoyi.system.service.ISysUserService;

class SysProfileControllerSeatGuardTest
{
    private SysProfileController controller;
    private ISysUserService userService;
    private TokenService tokenService;
    private BizStudentMapper bizStudentMapper;
    private PasswordSecurityService passwordSecurityService;
    private ClassroomGuardService classroomGuardService;
    private PermissionService permissionService;

    @BeforeEach
    void setUp()
    {
        controller = new SysProfileController();
        userService = mock(ISysUserService.class);
        tokenService = mock(TokenService.class);
        bizStudentMapper = mock(BizStudentMapper.class);
        passwordSecurityService = mock(PasswordSecurityService.class);
        classroomGuardService = mock(ClassroomGuardService.class);
        permissionService = mock(PermissionService.class);
        ReflectionTestUtils.setField(controller, "userService", userService);
        ReflectionTestUtils.setField(controller, "tokenService", tokenService);
        ReflectionTestUtils.setField(controller, "bizStudentMapper", bizStudentMapper);
        ReflectionTestUtils.setField(controller, "passwordSecurityService", passwordSecurityService);
        ReflectionTestUtils.setField(controller, "classroomGuardService", classroomGuardService);
        ReflectionTestUtils.setField(controller, "permissionService", permissionService);
    }

    @AfterEach
    void tearDown()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void updatePwdPreserves423CodeWhenBlockedBySeatGuard()
    {
        BizStudent student = student(20L);
        SysUser user = loginUser(20L);
        when(bizStudentMapper.selectBizStudentByUserId(20L)).thenReturn(student);
        doThrow(new ServiceException("当前账号与本节课确认的机位不一致", 423))
                .when(passwordSecurityService).assertSelfChangeAllowed(student);

        Map<String, String> params = new HashMap<>();
        params.put("oldPassword", "123456");
        params.put("newPassword", "654321");

        AjaxResult result = controller.updatePwd(params);

        assertEquals(Integer.valueOf(423), result.get(AjaxResult.CODE_TAG));
        assertEquals("当前账号与本节课确认的机位不一致", result.get(AjaxResult.MSG_TAG));
        verify(passwordSecurityService).recordSelfChange(student, user, false, "当前账号与本节课确认的机位不一致");
        verify(userService, never()).resetUserPwd(any(), anyString());
    }

    @Test
    void updatePwdKeeps500WhenBlockedByClassPasswordLock()
    {
        BizStudent student = student(20L);
        SysUser user = loginUser(20L);
        when(bizStudentMapper.selectBizStudentByUserId(20L)).thenReturn(student);
        doThrow(new ServiceException("当前班级已关闭学生自助修改密码，请联系任课教师重置"))
                .when(passwordSecurityService).assertSelfChangeAllowed(student);

        Map<String, String> params = new HashMap<>();
        params.put("oldPassword", "123456");
        params.put("newPassword", "654321");

        AjaxResult result = controller.updatePwd(params);

        assertEquals(Integer.valueOf(500), result.get(AjaxResult.CODE_TAG));
        verify(passwordSecurityService).recordSelfChange(eq(student), eq(user), eq(false), anyString());
        verify(userService, never()).resetUserPwd(any(), anyString());
    }

    @Test
    void updateProfileRejectsSeatBlockedStudentBeforeUpdatingUser()
    {
        BizStudent student = student(20L);
        loginUser(20L);
        when(permissionService.hasAnyRoles("admin,teacher,researcher")).thenReturn(false);
        when(bizStudentMapper.selectBizStudentByUserId(20L)).thenReturn(student);
        doThrow(new ServiceException("当前账号与本节课确认的机位不一致", 423))
                .when(classroomGuardService).assertCurrentLessonAllowed(student, "PROFILE", "修改个人信息");

        SysUser payload = new SysUser();
        payload.setNickName("新昵称");
        ServiceException ex = assertThrows(ServiceException.class, () -> controller.updateProfile(payload));

        assertEquals(Integer.valueOf(423), ex.getCode());
        verify(userService, never()).updateUserProfile(any());
    }

    @Test
    void avatarRejectsSeatBlockedStudentBeforeUpload()
    {
        BizStudent student = student(20L);
        loginUser(20L);
        when(permissionService.hasAnyRoles("admin,teacher,researcher")).thenReturn(false);
        when(bizStudentMapper.selectBizStudentByUserId(20L)).thenReturn(student);
        doThrow(new ServiceException("当前账号与本节课确认的机位不一致", 423))
                .when(classroomGuardService).assertCurrentLessonAllowed(student, "PROFILE", "修改头像");

        MockMultipartFile file = new MockMultipartFile(
                "avatarfile", "avatar.png", "image/png", "pngdata".getBytes(StandardCharsets.UTF_8));
        ServiceException ex = assertThrows(ServiceException.class, () -> controller.avatar(file));

        assertEquals(Integer.valueOf(423), ex.getCode());
        verify(userService, never()).updateUserAvatar(any(), anyString());
    }

    @Test
    void updateProfileAllowsTeacherWithoutCallingSeatGuard()
    {
        loginUser(30L);
        when(permissionService.hasAnyRoles("admin,teacher,researcher")).thenReturn(true);
        when(userService.updateUserProfile(any())).thenReturn(1);

        SysUser payload = new SysUser();
        payload.setNickName("教师A");
        AjaxResult result = controller.updateProfile(payload);

        assertTrue(result.isSuccess());
        verify(classroomGuardService, never()).assertCurrentLessonAllowed(any(), anyString(), anyString());
        verify(userService).updateUserProfile(any());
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

    private static SysUser loginUser(Long userId)
    {
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setDeptId(9L);
        user.setUserName("u" + userId);
        user.setPassword("hashed");
        LoginUser login = new LoginUser(userId, 9L, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(login, null, Collections.emptyList()));
        return user;
    }
}
