package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.BizLessonAssignment;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.ClassroomSecurityMapper;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;

class ClassroomGuardServiceTest
{
    private ClassroomGuardService service;
    private ClassroomSecurityMapper mapper;
    private SeatHelperService seatHelperService;
    private BizLessonAssignmentMapper assignmentMapper;
    private GuideSheetAccessService access;

    @BeforeEach
    void setUp()
    {
        service = new ClassroomGuardService();
        mapper = mock(ClassroomSecurityMapper.class);
        seatHelperService = mock(SeatHelperService.class);
        assignmentMapper = mock(BizLessonAssignmentMapper.class);
        access = mock(GuideSheetAccessService.class);
        ReflectionTestUtils.setField(service, "mapper", mapper);
        ReflectionTestUtils.setField(service, "seatHelperService", seatHelperService);
        ReflectionTestUtils.setField(service, "assignmentMapper", assignmentMapper);
        ReflectionTestUtils.setField(service, "access", access);
    }

    @AfterEach
    void tearDown()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void matchingConfirmedDeviceIsAllowedWithoutBlockedLog() throws Exception
    {
        BizStudent student = student();
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(current(10L));
        when(mapper.selectGuard(10L, 9L, "2025", "1")).thenReturn(guard(10L));
        when(seatHelperService.seatSnapshot(student)).thenReturn(seat("device-a"));
        when(mapper.selectAuthorization(10L, 9L, "2025", "1", 30L))
                .thenReturn(authorization("device-a"));

        assertDoesNotThrow(() -> service.assertAllowed(student, 10L, "SUBMIT", "作业"));
        verify(mapper, never()).insertAccessLog(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), anyString(), any(), eq(0), any());
    }

    @Test
    void differentLoginDeviceIsBlockedAndRecorded() throws Exception
    {
        BizStudent student = student();
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(current(10L));
        when(mapper.selectGuard(10L, 9L, "2025", "1")).thenReturn(guard(10L));
        when(seatHelperService.seatSnapshot(student)).thenReturn(seat("device-b"));
        when(mapper.selectAuthorization(10L, 9L, "2025", "1", 30L))
                .thenReturn(authorization("device-a"));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.assertAllowed(student, 10L, "SUBMIT", "作业"));

        assertEquals(Integer.valueOf(423), error.getCode());
        verify(mapper).insertAccessLog(eq(10L), eq(9L), eq("2025"), eq("1"), eq(30L),
                eq("device-b"), any(), any(), any(), eq("SUBMIT"), eq("作业"), eq(0), anyString());
    }

    @Test
    void missingSeatHelperIsNotLockedWhenGuardIsActive() throws Exception
    {
        BizStudent student = student();
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(current(10L));
        when(mapper.selectGuard(10L, 9L, "2025", "1")).thenReturn(guard(10L));
        when(seatHelperService.seatSnapshot(student)).thenReturn(null);

        // 没装助手或助手离线的学生拿不到内网 IP，按“不锁定”放行，且不写拦截日志。
        assertDoesNotThrow(() -> service.assertAllowed(student, 10L, "READ", "作品"));
        verify(mapper, never()).insertAccessLog(any(), any(), any(), any(), any(), any(), any(), any(),
                any(), anyString(), any(), eq(0), any());
    }

    @Test
    void seatWithoutPrivateLocalIpIsNotLocked() throws Exception
    {
        BizStudent student = student();
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(current(10L));
        when(mapper.selectGuard(10L, 9L, "2025", "1")).thenReturn(guard(10L));
        Map<String, Object> seat = seat("device-b");
        seat.put("localIp", "");
        when(seatHelperService.seatSnapshot(student)).thenReturn(seat);
        when(mapper.selectAuthorization(10L, 9L, "2025", "1", 30L))
                .thenReturn(authorization("device-a"));

        // 助手在线但报不出私网内网 IP（网页显示“获取中”）时同样不锁定。
        assertDoesNotThrow(() -> service.assertAllowed(student, 10L, "SUBMIT", "作业"));
        verify(mapper, never()).insertAccessLog(any(), any(), any(), any(), any(), any(), any(), any(),
                any(), anyString(), any(), eq(0), any());
    }

    @Test
    void stateForCurrentLessonReportsUnlockedWhenLocalIpIsMissing() throws Exception
    {
        BizStudent student = student();
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(current(10L));
        when(mapper.selectGuard(10L, 9L, "2025", "1")).thenReturn(guard(10L));
        when(seatHelperService.seatSnapshot(student)).thenReturn(null);

        Map<String, Object> state = service.stateForCurrentLesson(student);

        assertEquals(Boolean.TRUE, state.get("active"));
        assertEquals(Boolean.TRUE, state.get("allowed"));
        assertEquals(Boolean.FALSE, state.get("ipObserved"));
        assertEquals(Long.valueOf(10L), state.get("lessonId"));
    }

    @Test
    void previousLessonIsNotProtectedAfterAdvance() throws Exception
    {
        BizStudent student = student();
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(current(11L));

        assertDoesNotThrow(() -> service.assertAllowed(student, 10L, "READ", "历史作品"));
        verify(seatHelperService, never()).seatSnapshot(any());
    }

    @Test
    void missingGuardTableDegradesToUnprotected() throws Exception
    {
        BizStudent student = student();
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(current(10L));
        when(mapper.selectGuard(10L, 9L, "2025", "1")).thenThrow(new BadSqlGrammarException(
                "selectGuard", "select ...",
                new SQLException("Table 'biz_lesson_seat_guard' doesn't exist", "42S02", 1146)));

        assertDoesNotThrow(() -> service.assertAllowed(student, 10L, "READ", "作业"));
        verify(seatHelperService, never()).seatSnapshot(any());
    }

    @Test
    void guardConfirmedBeforeCurrentAssignmentIsIgnored() throws Exception
    {
        BizStudent student = student();
        BizLessonAssignment assignment = current(10L);
        assignment.setAssignTime(java.sql.Timestamp.valueOf("2026-01-02 10:00:00"));
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(assignment);
        Map<String, Object> guard = guard(10L);
        guard.put("confirmedAt", java.sql.Timestamp.valueOf("2026-01-01 10:00:00"));
        when(mapper.selectGuard(10L, 9L, "2025", "1")).thenReturn(guard);

        assertDoesNotThrow(() -> service.assertAllowed(student, 10L, "READ", "作业"));
        verify(seatHelperService, never()).seatSnapshot(any());
    }

    @Test
    void guardWithoutConfirmedAtIsNotTreatedAsEnabled() throws Exception
    {
        BizStudent student = student();
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(current(10L));
        Map<String, Object> guard = guard(10L);
        guard.remove("confirmedAt");
        when(mapper.selectGuard(10L, 9L, "2025", "1")).thenReturn(guard);

        assertDoesNotThrow(() -> service.assertAllowed(student, 10L, "READ", "作业"));
        verify(seatHelperService, never()).seatSnapshot(any());
    }

    @Test
    void requestsAndLogsDegradeToEmptyWhenGuardTablesAreMissing() throws Exception
    {
        when(access.requireManageableLessonClassDept(10L, "2025", "1")).thenReturn(9L);
        when(mapper.selectRequests(10L, 9L, "2025", "1"))
                .thenThrow(missingTable("biz_lesson_seat_request"));
        when(mapper.selectAccessLogs(10L, 9L, "2025", "1"))
                .thenThrow(missingTable("biz_lesson_seat_access_log"));

        assertTrue(service.requests(10L, "2025", "1").isEmpty());
        assertTrue(service.logs(10L, "2025", "1").isEmpty());
    }

    @Test
    void confirmReturnsReadableErrorWhenGuardTableIsMissing() throws Exception
    {
        loginTeacher(80L, 9L);
        when(access.requireManageableLessonClassDept(10L, "2025", "1")).thenReturn(9L);
        when(seatHelperService.isEnabled(9L)).thenReturn(true);
        when(assignmentMapper.selectCurrentAssignmentForUpdate("2025", "1", 9L)).thenReturn(current(10L));
        when(seatHelperService.classroom(10L, "2025", "1", "一号机房"))
                .thenReturn(classroom("device-a", "NORMAL"));
        when(mapper.deleteAuthorizations(10L, 9L, "2025", "1"))
                .thenThrow(missingTable("biz_lesson_seat_authorization"));
        Map<String, Object> selected = new LinkedHashMap<>();
        selected.put("studentId", 30L);
        selected.put("deviceId", "device-a");
        selected.put("localIp", "192.168.1.12");

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.confirm(10L, "2025", "1", "一号机房", Collections.singletonList(selected)));

        assertTrue(error.getMessage().contains("数据表尚未迁移"));
        verify(mapper, never()).confirmGuard(any(), any(), any(), any(), any(), any());
    }

    @Test
    void approveRejectsSameIpOccupiedByAnotherStudent() throws Exception
    {
        prepareApproveRequest();
        when(seatHelperService.classroom(10L, "2025", "1", "一号机房"))
                .thenReturn(classroom("device-b", "NORMAL"));
        when(mapper.selectAuthorizationByDevice(10L, 9L, "2025", "1", "device-b")).thenReturn(null);
        Map<String, Object> occupied = new LinkedHashMap<>();
        occupied.put("studentId", 31L);
        occupied.put("deviceId", "device-a");
        occupied.put("localIp", "192.168.1.12");
        when(mapper.selectAuthorizationsByLocalIp(10L, 9L, "2025", "1", "192.168.1.12"))
                .thenReturn(Collections.singletonList(occupied));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.resolveRequest(99L, true, ""));

        assertTrue(error.getMessage().contains("内网 IP"));
        verify(mapper, never()).resolveRequest(any(), anyString(), any(), anyString());
    }

    @Test
    void approveRejectsStaleDeviceSnapshot() throws Exception
    {
        prepareApproveRequest();
        when(seatHelperService.classroom(10L, "2025", "1", "一号机房"))
                .thenReturn(classroom("device-c", "NORMAL"));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.resolveRequest(99L, true, ""));

        assertTrue(error.getMessage().contains("机位已变化"));
        verify(mapper, never()).resolveRequest(any(), anyString(), any(), anyString());
    }

    @Test
    void stateForCurrentLessonReturnsBlockedWithLessonIdWhenDeviceMismatches() throws Exception
    {
        BizStudent student = student();
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(current(10L));
        when(mapper.selectGuard(10L, 9L, "2025", "1")).thenReturn(guard(10L));
        when(seatHelperService.seatSnapshot(student)).thenReturn(seat("device-b"));
        when(mapper.selectAuthorization(10L, 9L, "2025", "1", 30L))
                .thenReturn(authorization("device-a"));

        Map<String, Object> state = service.stateForCurrentLesson(student);

        assertEquals(Boolean.TRUE, state.get("active"));
        assertEquals(Boolean.FALSE, state.get("allowed"));
        assertEquals(Long.valueOf(10L), state.get("lessonId"));
    }

    @Test
    void stateForCurrentLessonReturnsAllowedWhenDeviceMatches() throws Exception
    {
        BizStudent student = student();
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(current(10L));
        when(mapper.selectGuard(10L, 9L, "2025", "1")).thenReturn(guard(10L));
        when(seatHelperService.seatSnapshot(student)).thenReturn(seat("device-a"));
        when(mapper.selectAuthorization(10L, 9L, "2025", "1", 30L))
                .thenReturn(authorization("device-a"));

        Map<String, Object> state = service.stateForCurrentLesson(student);

        assertEquals(Boolean.TRUE, state.get("active"));
        assertEquals(Boolean.TRUE, state.get("allowed"));
        assertEquals(Long.valueOf(10L), state.get("lessonId"));
    }

    @Test
    void stateForCurrentLessonReturnsInactiveWhenNoCurrentLessonOrMissingTable()
    {
        BizStudent student = student();
        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(null);

        Map<String, Object> noLesson = service.stateForCurrentLesson(student);
        assertEquals(Boolean.FALSE, noLesson.get("active"));
        assertEquals(Boolean.TRUE, noLesson.get("allowed"));

        when(assignmentMapper.selectCurrentAssignment("2025", "1", 9L)).thenReturn(current(10L));
        when(mapper.selectGuard(10L, 9L, "2025", "1"))
                .thenThrow(missingTable("biz_lesson_seat_guard"));

        Map<String, Object> missing = service.stateForCurrentLesson(student);
        assertEquals(Boolean.FALSE, missing.get("active"));
        assertEquals(Boolean.TRUE, missing.get("allowed"));
        assertFalse(missing.containsKey("message"));
    }

    private void prepareApproveRequest()
    {
        loginTeacher(80L, 9L);
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("requestId", 99L);
        request.put("lessonId", 10L);
        request.put("deptId", 9L);
        request.put("entryYear", "2025");
        request.put("classCode", "1");
        request.put("studentId", 30L);
        request.put("deviceId", "device-b");
        request.put("roomName", "一号机房");
        request.put("seatName", "12号机");
        request.put("localIp", "192.168.1.12");
        request.put("status", "PENDING");
        when(mapper.selectRequest(99L)).thenReturn(request);
        when(access.requireManageableLessonClassDept(10L, "2025", "1")).thenReturn(9L);
        when(assignmentMapper.selectCurrentAssignmentForUpdate("2025", "1", 9L)).thenReturn(current(10L));
        when(mapper.selectRequestForUpdate(99L)).thenReturn(request);
        when(mapper.selectGuard(10L, 9L, "2025", "1")).thenReturn(guard(10L));
    }

    private static void loginTeacher(Long userId, Long deptId)
    {
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setDeptId(deptId);
        LoginUser login = new LoginUser(userId, deptId, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(login, null, Collections.emptyList()));
    }

    private static BadSqlGrammarException missingTable(String table)
    {
        return new BadSqlGrammarException("guardMapper", "select ...",
                new SQLException("Table '" + table + "' doesn't exist", "42S02", 1146));
    }

    private static Map<String, Object> classroom(String deviceId, String state)
    {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("studentId", 30L);
        row.put("deviceId", deviceId);
        row.put("roomName", "一号机房");
        row.put("seatName", "12号机");
        row.put("localIp", "192.168.1.12");
        row.put("state", state);
        Map<String, Object> classroom = new LinkedHashMap<>();
        classroom.put("enabled", true);
        classroom.put("roomName", "一号机房");
        classroom.put("rows", Collections.singletonList(row));
        return classroom;
    }

    private static BizStudent student()
    {
        BizStudent student = new BizStudent();
        student.setStudentId(30L);
        student.setDeptId(9L);
        student.setEntryYear("2025");
        student.setClassCode("1");
        return student;
    }

    private static BizLessonAssignment current(Long lessonId)
    {
        BizLessonAssignment assignment = new BizLessonAssignment();
        assignment.setLessonId(lessonId);
        return assignment;
    }

    private static Map<String, Object> guard(Long lessonId)
    {
        Map<String, Object> guard = new LinkedHashMap<>();
        guard.put("lessonId", lessonId);
        guard.put("enabled", 1);
        guard.put("confirmedAt", new java.sql.Timestamp(System.currentTimeMillis()));
        return guard;
    }

    private static Map<String, Object> seat(String deviceId)
    {
        Map<String, Object> seat = new LinkedHashMap<>();
        seat.put("deviceId", deviceId);
        seat.put("roomName", "一号机房");
        seat.put("seatName", "12号机");
        seat.put("localIp", "192.168.1.12");
        return seat;
    }

    private static Map<String, Object> authorization(String deviceId)
    {
        Map<String, Object> authorization = new LinkedHashMap<>();
        authorization.put("studentId", 30L);
        authorization.put("deviceId", deviceId);
        authorization.put("roomName", "一号机房");
        authorization.put("seatName", "12号机");
        authorization.put("localIp", "192.168.1.12");
        return authorization;
    }
}
