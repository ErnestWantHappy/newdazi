package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import java.util.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.mapper.PasswordSecurityMapper;
import com.ruoyi.common.constant.CacheConstants;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.framework.web.service.TokenService;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ISysUserService;

/** 行政班改密锁默认关闭；锁开启后学生自助改密必须被拒绝。 */
class PasswordSecurityServiceTest
{
    private PasswordSecurityService service;
    private PasswordSecurityMapper mapper;
    private ClassroomGuardService guard;

    @BeforeEach
    void setUp()
    {
        service = new PasswordSecurityService();
        mapper = org.mockito.Mockito.mock(PasswordSecurityMapper.class);
        guard = mock(ClassroomGuardService.class);
        ReflectionTestUtils.setField(service, "mapper", mapper);
        ReflectionTestUtils.setField(service, "classroomGuardService", guard);
    }

    @Test
    void missingPolicyMeansUnlocked()
    {
        when(mapper.selectClassLocked(9L, "2024", "1")).thenReturn(null);

        assertFalse(service.isClassLocked(student()));
    }

    @Test
    void lockedClassRejectsSelfChange()
    {
        when(mapper.selectClassLocked(9L, "2024", "1")).thenReturn(1);

        assertTrue(service.isClassLocked(student()));
        assertThrows(ServiceException.class, () -> service.assertSelfChangeAllowed(student()));
    }

    @Test
    void classLockStillAppliesWhenUsingTeacherResetPassword()
    {
        when(mapper.selectClassLocked(9L, "2024", "1")).thenReturn(1);

        assertThrows(ServiceException.class, () -> service.assertSelfChangeAllowed(student()));

        verify(guard).assertCurrentLessonAllowed(any(), eq("PASSWORD"), any());
        verify(mapper).selectClassLocked(9L, "2024", "1");
    }

    private final SeatHelperService seats = mock(SeatHelperService.class);

    private SysUser login() {
        SysUser user = new SysUser();
        user.setUserId(33L);
        user.setUserName("tester");
        user.setDeptId(9L);
        LoginUser login = new LoginUser(33L, 9L, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(login, null, Collections.emptyList()));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Real-IP", "10.1.2.3");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        ReflectionTestUtils.setField(service, "seatHelperService", seats);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());
        return user;
    }

    @org.junit.jupiter.api.AfterEach
    void clean() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test void sharedGatewayIsAuditedWithoutAnAlert() throws Exception {
        SysUser user = login();
        service.recordSelfChange(student(), user, true, null);
        verify(seats).seatSnapshot(any());
        verify(mapper).insertAudit(argThat(row -> "10.1.2.3".equals(row.get("requestIp")) && row.get("seatDeviceId") == null));
        verify(mapper, never()).selectRecentSelfChangeTargets(any(),any(),any(),any());
    }

    @Test void oneSnapshotIsUsedForAuditAndRisk() throws Exception {
        SysUser user = login();
        when(seats.seatSnapshot(any())).thenReturn(Collections.singletonMap("deviceId", "d1"));
        when(mapper.selectRecentSelfChangeTargets(eq(9L), eq("DEVICE"), eq("d1"), any())).thenReturn(
                Arrays.asList(Collections.singletonMap("targetStudentId",1L), Collections.singletonMap("targetStudentId",2L)));
        when(mapper.selectOpenRiskEvent(eq(9L), eq("DEVICE"), eq("d1"), any())).thenReturn(null);
        when(mapper.insertRiskEvent(any())).thenAnswer(call -> {
            Map<String,Object> row = call.getArgument(0);
            row.put("eventId", 44L);
            return 1;
        });
        assertEquals(Long.valueOf(44), service.recordSelfChange(student(), user, true, null));
        verify(seats).seatSnapshot(any());
        verify(mapper).insertAudit(argThat(row -> "d1".equals(row.get("seatDeviceId"))));
        verify(mapper).insertRiskEvent(argThat(row -> "d1".equals(row.get("sourceKey"))));
    }

    @Test void teacherOnlyGetsNamesInCurrentlyManagedClasses() throws Exception {
        login();
        Map<String,Object> row = new HashMap<>();
        Map<String,Object> managed = new HashMap<>();
        managed.put("entryYear","2024");
        managed.put("classCode","1");
        Map<String,Object> other = new HashMap<>(managed);
        other.put("classCode","2");
        other.put("targetStudentName","其他班学生");
        ObjectMapper json = new ObjectMapper();
        row.put("targetStudentsJson",json.writeValueAsString(Arrays.asList(managed,other)));
        when(mapper.selectRiskEventsForTeacher(9L,33L,10)).thenReturn(Collections.singletonList(row));
        when(mapper.selectManagedClassPolicies(33L,9L)).thenReturn(Collections.singletonList(managed));
        assertEquals(json.readTree(json.writeValueAsString(Collections.singletonList(managed))),
                json.readTree((String)service.events(10).get(0).get("targetStudentsJson")));
    }

    private static BizStudent student()
    {
        BizStudent student = new BizStudent();
        student.setStudentId(1L);
        student.setDeptId(9L);
        student.setEntryYear("2024");
        student.setClassCode("1");
        return student;
    }

    @Test
    void batchResetDefersIndividualKickAndSupportsBatchKick()
    {
        SysUser caller = login();
        SysUser target = new SysUser();
        target.setUserId(101L);
        target.setUserName("stu101");
        target.setDeptId(9L);

        SysUserMapper userMapper = mock(SysUserMapper.class);
        BizStudentMapper studentMapper = mock(BizStudentMapper.class);
        ISysUserService userService = mock(ISysUserService.class);
        TokenService tokenService = mock(TokenService.class);
        RedisCache redisCache = mock(RedisCache.class);
        ReflectionTestUtils.setField(service, "userMapper", userMapper);
        ReflectionTestUtils.setField(service, "studentMapper", studentMapper);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "tokenService", tokenService);
        ReflectionTestUtils.setField(service, "redisCache", redisCache);

        when(userMapper.selectUserById(101L)).thenReturn(target);
        when(studentMapper.selectBizStudentByUserId(101L)).thenReturn(student());
        when(userService.resetPwd(any(SysUser.class))).thenReturn(1);

        boolean ok = service.resetStudentPassword(
                101L, "TEACHER_RESET", "教师重置学生密码", "$2a$10$precomputedHash", false);
        assertTrue(ok);
        verify(userService).resetPwd(argThat(u -> Long.valueOf(101L).equals(u.getUserId())
                && "$2a$10$precomputedHash".equals(u.getPassword())));
        verify(redisCache).deleteObject(CacheConstants.PWD_ERR_CNT_KEY + "stu101");
        verify(tokenService, never()).kickUserSessions(any(), any());
        assertEquals(Long.valueOf(33L), caller.getUserId());

        List<Long> ids = Arrays.asList(101L, 102L);
        when(tokenService.kickUsersSessions(ids)).thenReturn(2);
        assertEquals(2, service.kickStudentSessions(ids));
        verify(tokenService).kickUsersSessions(ids);
    }
}
