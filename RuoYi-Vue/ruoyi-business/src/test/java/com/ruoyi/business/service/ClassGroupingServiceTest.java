package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import com.ruoyi.business.domain.BizLesson;
import com.ruoyi.business.mapper.BizClassroomPerformanceMapper;
import com.ruoyi.business.mapper.BizLessonMapper;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
import com.ruoyi.business.mapper.ClassGroupingMapper;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;

class ClassGroupingServiceTest
{
    private ClassGroupingService service;
    private ClassGroupingMapper mapper;
    private BizLessonMapper lessonMapper;
    private BizLessonQuestionMapper lessonQuestionMapper;
    private BizClassroomPerformanceMapper performanceMapper;
    private ClassroomTaskStateService taskStateService;

    @BeforeEach
    void setUp()
    {
        service = new ClassGroupingService();
        mapper = mock(ClassGroupingMapper.class);
        lessonMapper = mock(BizLessonMapper.class);
        lessonQuestionMapper = mock(BizLessonQuestionMapper.class);
        performanceMapper = mock(BizClassroomPerformanceMapper.class);
        taskStateService = mock(ClassroomTaskStateService.class);
        ReflectionTestUtils.setField(service, "mapper", mapper);
        ReflectionTestUtils.setField(service, "lessonMapper", lessonMapper);
        ReflectionTestUtils.setField(service, "lessonQuestionMapper", lessonQuestionMapper);
        ReflectionTestUtils.setField(service, "performanceMapper", performanceMapper);
        ReflectionTestUtils.setField(service, "taskStateService", taskStateService);
        StudentPresenceService presenceService = mock(StudentPresenceService.class);
        ReflectionTestUtils.setField(service, "presenceService", presenceService);
        when(mapper.countManagedClass(200L, 9L, "2025", "1")).thenReturn(1);
        when(mapper.selectManagedClassDeptIds(200L, "2025", "1")).thenReturn(Collections.singletonList(9L));
        when(presenceService.summary(anyList())).thenReturn(Collections.<Long, Map<String, Object>>emptyMap());
        when(lessonQuestionMapper.selectDetailsByLessonId(org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(Collections.emptyList());
        when(performanceMapper.selectByStudentIdsAndLessons(anyList(), anyList(),
                org.mockito.ArgumentMatchers.anyLong())).thenReturn(Collections.emptyList());
        when(taskStateService.listClassSummary(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString())).thenReturn(Collections.emptyList());

        SysUser user = new SysUser();
        user.setUserId(200L);
        user.setDeptId(9L);
        user.setUserName("teacher200");
        LoginUser loginUser = new LoginUser(200L, 9L, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, Collections.emptyList()));
    }

    @AfterEach
    void tearDown()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldRejectUnknownLayoutStudentBeforeDeletingExistingLayout()
    {
        when(mapper.selectClassStudents(9L, "2025", "1")).thenReturn(Collections.singletonList(student(101L)));
        Map<String, Object> request = new HashMap<String, Object>();
        request.put("columnsCount", 6);
        request.put("items", Collections.singletonList(layoutItem(999L)));

        assertThrows(ServiceException.class, () -> service.saveLayout(200L, 9L, "2025", "1", request));

        verify(mapper, never()).deleteLayoutItems(org.mockito.ArgumentMatchers.any(Long.class));
        verify(mapper, never()).insertLayout(anyMap());
        verify(mapper, never()).updateLayout(anyMap());
    }

    @Test
    void shouldRequireLessonAssignmentBeforeFreezingSnapshot()
    {
        BizLesson lesson = new BizLesson();
        lesson.setLessonId(300L);
        lesson.setDeptId(9L);
        lesson.setCreatorId(200L);
        when(lessonMapper.selectBizLessonByLessonId(300L)).thenReturn(lesson);
        when(mapper.countLessonAssignment(300L, 9L, "2025", "1")).thenReturn(0);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.generateSnapshot(200L, 300L, "2025", "1", 400L));

        assertEquals("课程未指派给该班级，不能冻结分组快照", error.getMessage());
        verify(mapper, never()).insertSnapshot(anyMap());
    }

    @Test
    void shouldCreateNextVersionForSameSchemeName()
    {
        when(mapper.selectClassStudents(9L, "2025", "1")).thenReturn(Collections.singletonList(student(101L)));
        when(mapper.selectNextSchemeVersion(9L, "2025", "1", "默认分组")).thenReturn(2);
        when(mapper.insertScheme(anyMap())).thenAnswer(invocation -> {
            invocation.<Map<String, Object>>getArgument(0).put("schemeId", 500L);
            return 1;
        });
        when(mapper.insertGroup(anyMap())).thenAnswer(invocation -> {
            invocation.<Map<String, Object>>getArgument(0).put("groupId", 600L);
            return 1;
        });
        Map<String, Object> stored = new LinkedHashMap<String, Object>();
        stored.put("schemeId", 500L);
        when(mapper.selectScheme(500L)).thenReturn(stored);
        when(mapper.selectGroups(500L)).thenReturn(new ArrayList<Map<String, Object>>());
        when(mapper.selectMembers(500L)).thenReturn(new ArrayList<Map<String, Object>>());

        Map<String, Object> group = new HashMap<String, Object>();
        group.put("studentIds", Collections.singletonList(101L));
        Map<String, Object> request = new HashMap<String, Object>();
        request.put("schemeName", "默认分组");
        request.put("groups", Collections.singletonList(group));

        service.saveScheme(200L, 9L, "2025", "1", request);

        verify(mapper).selectNextSchemeVersion(9L, "2025", "1", "默认分组");
        ArgumentCaptor<Map<String, Object>> schemeCaptor = mapCaptor();
        verify(mapper).insertScheme(schemeCaptor.capture());
        Map<String, Object> scheme = schemeCaptor.getValue();
        assertEquals(9L, scheme.get("deptId"));
        assertEquals("2025", scheme.get("entryYear"));
        assertEquals("1", scheme.get("classCode"));
        assertEquals("默认分组", scheme.get("schemeName"));
        assertEquals(2, scheme.get("schemeVersion"));
        assertEquals(200L, scheme.get("creatorUserId"));
    }

    @Test
    void shouldUseManagedClassDepartmentInsteadOfTeachersCurrentDepartment()
    {
        when(mapper.selectManagedClassDeptIds(200L, "2025", "1")).thenReturn(Collections.singletonList(169L));
        when(mapper.selectDesktopStudents(169L, "2025", "1", null))
                .thenReturn(Collections.singletonList(student(101L)));

        Map<String, Object> desktop = service.desktop(200L, 9L, "2025", "1");

        assertEquals(1, ((List<?>) desktop.get("students")).size());
        verify(mapper).selectDesktopStudents(169L, "2025", "1", null);
        verify(mapper, never()).selectDesktopStudents(9L, "2025", "1", null);
    }

    @Test
    void shouldUseCurrentDepartmentForAmbiguousClass()
    {
        when(mapper.selectManagedClassDeptIds(200L, "2025", "1")).thenReturn(java.util.Arrays.asList(9L, 169L));
        when(mapper.selectDesktopStudents(9L, "2025", "1", null))
                .thenReturn(Collections.singletonList(student(101L)));

        Map<String, Object> desktop = service.desktop(200L, 9L, "2025", "1");

        assertEquals(1, ((List<?>) desktop.get("students")).size());
        verify(mapper).selectDesktopStudents(9L, "2025", "1", null);
        verify(mapper, never()).selectDesktopStudents(169L, "2025", "1", null);
    }

    @Test
    void shouldRejectAmbiguousClassWhenCurrentDepartmentOutsideManagedSchools()
    {
        when(mapper.selectManagedClassDeptIds(200L, "2025", "1")).thenReturn(java.util.Arrays.asList(9L, 169L));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.desktop(200L, 5L, "2025", "1"));

        assertEquals("该年级班号在多个学校存在，请从具体课程或班级入口进入", error.getMessage());
        verify(mapper, never()).selectDesktopStudents(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldResolveAmbiguousOverviewByCurrentDepartment()
    {
        when(lessonMapper.selectBizLessonByLessonId(300L)).thenReturn(ownedLesson());
        when(mapper.selectManagedClassDeptIds(200L, "2025", "1")).thenReturn(java.util.Arrays.asList(9L, 169L));
        when(mapper.selectDesktopStudents(9L, "2025", "1", null))
                .thenReturn(Collections.singletonList(student(101L)));
        when(mapper.selectDesktopAnswerOverview(300L, Collections.singletonList(101L)))
                .thenReturn(Collections.emptyList());

        Map<String, Object> overview = service.desktopOverview(200L, 9L, 300L, "2025", "1");

        assertEquals(1, ((List<?>) overview.get("students")).size());
        verify(mapper).selectDesktopStudents(9L, "2025", "1", null);
        verify(mapper, never()).selectDesktopStudents(169L, "2025", "1", null);
    }

    @Test
    void shouldRejectOverviewWhenLessonBelongsToAnotherSchool()
    {
        BizLesson lesson = ownedLesson();
        lesson.setDeptId(169L);
        when(lessonMapper.selectBizLessonByLessonId(300L)).thenReturn(lesson);
        when(mapper.selectManagedClassDeptIds(200L, "2025", "1")).thenReturn(java.util.Arrays.asList(9L, 169L));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.desktopOverview(200L, 9L, 300L, "2025", "1"));

        assertEquals("课程不存在或不属于当前学校", error.getMessage());
        verify(mapper, never()).selectDesktopStudents(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldRejectAutoFreezeWithoutGroupCount()
    {
        BizLesson lesson = ownedLesson();
        when(lessonMapper.selectBizLessonByLessonId(300L)).thenReturn(lesson);
        when(mapper.countLessonAssignment(300L, 9L, "2025", "1")).thenReturn(1);
        when(mapper.selectSnapshot(300L, 9L, "2025", "1")).thenReturn(null);

        assertThrows(ServiceException.class,
                () -> service.generateSnapshotAuto(200L, 300L, "2025", "1", new HashMap<String, Object>()));
        verify(mapper, never()).insertSnapshot(anyMap());
    }

    @Test
    void shouldReuseExistingSnapshotForAutoFreeze()
    {
        BizLesson lesson = ownedLesson();
        when(lessonMapper.selectBizLessonByLessonId(300L)).thenReturn(lesson);
        when(mapper.countLessonAssignment(300L, 9L, "2025", "1")).thenReturn(1);
        Map<String, Object> existing = new HashMap<String, Object>();
        existing.put("snapshotId", 500L);
        when(mapper.selectSnapshot(300L, 9L, "2025", "1")).thenReturn(existing);
        Map<String, Object> request = new HashMap<String, Object>();
        request.put("groupCount", 3);

        Map<String, Object> result = service.generateSnapshotAuto(200L, 300L, "2025", "1", request);

        assertEquals(Boolean.TRUE, result.get("existed"));
        verify(mapper, never()).insertScheme(anyMap());
        verify(mapper, never()).insertSnapshot(anyMap());
    }

    @Test
    void shouldPreviewByGroupCountForFortyStudents()
    {
        when(mapper.selectClassStudents(9L, "2025", "1")).thenReturn(students(40));
        Map<String, Object> request = new HashMap<String, Object>();
        request.put("groupCount", 9);

        Map<String, Object> result = service.previewScheme(200L, 9L, "2025", "1", request);

        List<Map<String, Object>> groups = (List<Map<String, Object>>) result.get("groups");
        assertEquals(9, groups.size());
        int total = 0;
        for (Map<String, Object> group : groups)
        {
            int size = ((List<?>) group.get("studentIds")).size();
            assertTrue(size == 4 || size == 5);
            total += size;
        }
        assertEquals(40, total);
    }

    @Test
    void shouldPreviewByMembersPerGroup()
    {
        when(mapper.selectClassStudents(9L, "2025", "1")).thenReturn(students(40));
        Map<String, Object> request = new HashMap<String, Object>();
        request.put("membersPerGroup", 6);

        Map<String, Object> result = service.previewScheme(200L, 9L, "2025", "1", request);

        List<Map<String, Object>> groups = (List<Map<String, Object>>) result.get("groups");
        assertEquals(7, groups.size());
        int total = 0;
        for (Map<String, Object> group : groups)
        {
            int size = ((List<?>) group.get("studentIds")).size();
            assertTrue(size == 5 || size == 6);
            total += size;
        }
        assertEquals(40, total);
    }

    @Test
    void shouldAllowEmptyGroupWithoutGhostLeader()
    {
        when(mapper.selectClassStudents(9L, "2025", "1"))
                .thenReturn(java.util.Arrays.asList(student(101L), student(102L)));
        when(mapper.selectNextSchemeVersion(9L, "2025", "1", "九组")).thenReturn(1);
        when(mapper.insertScheme(anyMap())).thenAnswer(invocation -> {
            invocation.<Map<String, Object>>getArgument(0).put("schemeId", 500L);
            return 1;
        });
        when(mapper.insertGroup(anyMap())).thenAnswer(invocation -> {
            invocation.<Map<String, Object>>getArgument(0).put("groupId", 600L);
            return 1;
        });
        Map<String, Object> stored = new LinkedHashMap<String, Object>();
        stored.put("schemeId", 500L);
        when(mapper.selectScheme(500L)).thenReturn(stored);
        when(mapper.selectGroups(500L)).thenReturn(new ArrayList<Map<String, Object>>());
        when(mapper.selectMembers(500L)).thenReturn(new ArrayList<Map<String, Object>>());

        Map<String, Object> emptyGroup = new HashMap<String, Object>();
        emptyGroup.put("studentIds", Collections.emptyList());
        Map<String, Object> filledGroup = new HashMap<String, Object>();
        filledGroup.put("studentIds", java.util.Arrays.asList(101L, 102L));
        Map<String, Object> request = new HashMap<String, Object>();
        request.put("schemeName", "九组");
        request.put("groups", java.util.Arrays.asList(emptyGroup, filledGroup));

        service.saveScheme(200L, 9L, "2025", "1", request);

        ArgumentCaptor<Map<String, Object>> groupCaptor = mapCaptor();
        verify(mapper, org.mockito.Mockito.times(2)).insertGroup(groupCaptor.capture());
        assertNull(groupCaptor.getAllValues().get(0).get("leaderStudentId"));
    }

    @Test
    void shouldRejectEmptyGroupWithLeader()
    {
        when(mapper.selectClassStudents(9L, "2025", "1"))
                .thenReturn(java.util.Arrays.asList(student(101L), student(102L)));
        when(mapper.selectNextSchemeVersion(9L, "2025", "1", "九组")).thenReturn(1);
        when(mapper.insertScheme(anyMap())).thenAnswer(invocation -> {
            invocation.<Map<String, Object>>getArgument(0).put("schemeId", 500L);
            return 1;
        });
        Map<String, Object> group = new HashMap<String, Object>();
        group.put("studentIds", Collections.emptyList());
        group.put("leaderStudentId", 101L);
        Map<String, Object> request = new HashMap<String, Object>();
        request.put("schemeName", "九组");
        request.put("groups", Collections.singletonList(group));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.saveScheme(200L, 9L, "2025", "1", request));

        assertEquals("空分组不能指定组长", error.getMessage());
        verify(mapper, never()).insertGroup(anyMap());
    }

    private static BizLesson ownedLesson()
    {
        BizLesson lesson = new BizLesson();
        lesson.setLessonId(300L);
        lesson.setDeptId(9L);
        lesson.setCreatorId(200L);
        return lesson;
    }

    private static Map<String, Object> student(Long studentId)
    {
        Map<String, Object> student = new HashMap<String, Object>();
        student.put("studentId", studentId);
        return student;
    }

    private static List<Map<String, Object>> students(int count)
    {
        List<Map<String, Object>> students = new ArrayList<Map<String, Object>>();
        for (int i = 1; i <= count; i++) students.add(student((long) i));
        return students;
    }

    private static Map<String, Object> layoutItem(Long studentId)
    {
        Map<String, Object> item = new HashMap<String, Object>();
        item.put("studentId", studentId);
        return item;
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private static ArgumentCaptor<Map<String, Object>> mapCaptor()
    {
        return (ArgumentCaptor) ArgumentCaptor.forClass(Map.class);
    }

}
