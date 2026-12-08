package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.ruoyi.business.config.StudyCompanionProperties;
import com.ruoyi.business.config.StudyCompanionProperties.LessonMapping;
import com.ruoyi.business.domain.BizLesson;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.domain.BizTextbookBook;
import com.ruoyi.business.domain.BizTextbookSection;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.BizLessonMapper;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.mapper.BizTextbookMapper;
import com.ruoyi.business.mapper.ClassGroupingMapper;
import com.ruoyi.business.util.AcademicYearUtils;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.framework.web.service.PermissionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class StudyCompanionServiceTest
{
    private static final Long USER = 2L;
    private static final Long SCHOOL = 10L;
    private static final Long LESSON = 20L;
    private static final Long BOOK = 3L;
    private static final URI CLASSROOM = URI.create("https://class.example.test/");
    private static final URI PREVIEW = URI.create("https://preview.example.test/");

    private final StudyCompanionProperties settings = new StudyCompanionProperties();
    private final StudyCompanionProbe probe = mock(StudyCompanionProbe.class);
    private final BizTextbookMapper textbooks = mock(BizTextbookMapper.class);
    private final BizLessonMapper lessons = mock(BizLessonMapper.class);
    private final BizLessonAssignmentMapper assignments = mock(BizLessonAssignmentMapper.class);
    private final BizStudentMapper students = mock(BizStudentMapper.class);
    private final ClassGroupingMapper grouping = mock(ClassGroupingMapper.class);
    private final ICountyExamService exams = mock(ICountyExamService.class);
    private final PermissionService permissions = mock(PermissionService.class);
    private final StudyCompanionService service = new StudyCompanionService(settings, probe, textbooks, lessons,
            assignments, students, grouping, exams, permissions);
    private final ObjectMapper json = new ObjectMapper();

    private String entryYear;
    private BizTextbookBook mappedBook;
    private BizTextbookSection section;
    private LessonMapping mapping;
    private BizStudent student;

    @BeforeEach
    void setup()
    {
        signIn(SCHOOL, "teacher");
        int academicYear = AcademicYearUtils.resolveAcademicStartYear(LocalDate.now());
        entryYear = String.valueOf(academicYear - 2);
        settings.setEnabled(true);
        settings.setDeptId(SCHOOL);
        settings.setPreviewOrigin(PREVIEW.toString());
        settings.setClassroomOrigin(CLASSROOM.toString());
        settings.setAcademicYear(academicYear);
        settings.setEntryYear(entryYear);
        settings.setClassCode("1");
        mapping = new LessonMapping();
        mapping.setBookCode("xxkj-3-0-2026");
        mapping.setSectionKey("lesson-5");
        mapping.setTitle("对话智能“小搭档”");
        mapping.setCompanionLesson(7);
        settings.setLessons(Collections.singletonList(mapping));

        mappedBook = new BizTextbookBook();
        mappedBook.setBookId(BOOK);
        mappedBook.setBookCode("xxkj-3-0-2026");
        mappedBook.setShortTitle("三上");
        mappedBook.setGrade(3);
        section = new BizTextbookSection();
        section.setSectionKey("lesson-5");
        section.setKind("LESSON");
        section.setTitle(mapping.getTitle());
        when(textbooks.selectBookById(BOOK)).thenReturn(mappedBook);
        when(textbooks.selectBookList()).thenReturn(Collections.singletonList(mappedBook));
        when(textbooks.selectSectionsByBookId(BOOK)).thenReturn(Collections.singletonList(section));

        BizLesson lesson = new BizLesson();
        lesson.setDeptId(SCHOOL);
        lesson.setTextbookBookId(BOOK);
        lesson.setTextbookSectionKey(section.getSectionKey());
        when(lessons.selectBizLessonByLessonId(LESSON)).thenReturn(lesson);
        when(assignments.selectCurrentLessonByClass(entryYear, "1", SCHOOL)).thenReturn(LESSON);
        when(grouping.countManagedClass(USER, SCHOOL, entryYear, "1")).thenReturn(1);
        when(permissions.hasPermi("business:teacherClass:list")).thenReturn(true);

        student = new BizStudent();
        student.setEntryYear(entryYear);
        student.setClassCode("01");
        student.setStudentNo("09");
        when(students.selectBizStudentByUserId(USER)).thenReturn(student);
        when(exams.checkCurrentStudentExam()).thenReturn(Collections.singletonMap("hasExam", false));
        when(probe.activeSession(CLASSROOM)).thenReturn(NullNode.getInstance());
    }

    @AfterEach
    void signOut()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void libraryOpensIndependentPreviewUsingTheReviewedMapping()
    {
        signIn(SCHOOL, "researcher");
        assertEquals(false, service.catalog().get("dashboard"));
        assertEquals("https://preview.example.test/", service.openPreview(null, null));
        assertEquals("https://preview.example.test/3a/?guest=1&lesson=7", service.openPreview(BOOK, "lesson-5"));
        assertThrows(ServiceException.class, service::openDashboard);
    }

    @Test
    @SuppressWarnings("unchecked")
    void catalogOnlyListsBooksWithMappedSections()
    {
        BizTextbookBook unmapped = new BizTextbookBook();
        unmapped.setBookId(4L);
        unmapped.setBookCode("xxkj-4-0-2026");
        unmapped.setGrade(4);
        when(textbooks.selectBookList()).thenReturn(Arrays.asList(mappedBook, unmapped));

        Map<Long, java.util.List<String>> books = (Map<Long, java.util.List<String>>)
                service.catalog().get("books");
        assertEquals(Collections.singletonList("lesson-5"), books.get(BOOK));
        assertFalse(books.containsKey(4L));
    }

    @Test
    void unmappedOrChangedTitleCannotOpenAndPrimaryEditionIsRequired()
    {
        section.setTitle("另一课");
        assertThrows(ServiceException.class, () -> service.openPreview(BOOK, "lesson-5"));
        assertFalse(service.studentAvailable(LESSON));
        assertThrows(ServiceException.class, () -> service.openPreview(99L, null));
        verifyNoInteractions(probe);
    }

    @Test
    void duplicateMappingFailsClosed()
    {
        settings.setLessons(Arrays.asList(mapping, mapping));
        assertFalse(service.classroomAvailable(LESSON, entryYear, "1"));
    }

    @Test
    void defaultOffAndOtherSchoolsNeverProbeOrExposeExternalAddresses()
    {
        settings.setEnabled(false);
        assertFalse(service.studentAvailable(LESSON));
        assertThrows(ServiceException.class, () -> service.openPreview(null, null));
        settings.setEnabled(true);
        signIn(99L, "teacher");
        assertFalse(service.classroomAvailable(LESSON, entryYear, "1"));
        assertEquals(false, service.catalog().get("preview"));
        verifyNoInteractions(probe, assignments, textbooks);
    }

    @Test
    void classroomRequiresCurrentAssignedLessonAndRealTeacherRole()
    {
        assertTrue(service.classroomAvailable(LESSON, entryYear, "01"));
        assertFalse(service.classroomAvailable(21L, entryYear, "1"));
        assertFalse(service.classroomAvailable(LESSON, entryYear, "2"));
        assertFalse(service.classroomAvailable(LESSON, "1999", "1"));
        signIn(SCHOOL, "admin");
        assertFalse(service.classroomAvailable(LESSON, entryYear, "1"));
        signIn(SCHOOL, "teacher", "researcher");
        assertTrue(service.classroomAvailable(LESSON, entryYear, "1"));
        when(grouping.countManagedClass(USER, SCHOOL, entryYear, "1")).thenReturn(0);
        assertFalse(service.classroomAvailable(LESSON, entryYear, "1"));
    }

    @Test
    void occupiedClassroomIsBlockedAndIdleClassroomReturnsCredentialFreeDashboard() throws Exception
    {
        Map<String, Object> opened = service.openClassroom(LESSON, entryYear, "1");
        assertEquals("https://class.example.test/teacher.html", opened.get("url"));
        assertEquals("301", opened.get("classCode"));
        assertEquals(7, opened.get("lesson"));
        when(probe.activeSession(CLASSROOM)).thenReturn(json.readTree("{\"cls\":\"302\"}"));
        ServiceException error = assertThrows(ServiceException.class, () -> service.openClassroom(LESSON, entryYear, "1"));
        assertTrue(error.getMessage().contains("302班"));
    }

    @Test
    void studentCanOnlyOpenMatchingActiveClassLessonWithoutIdentityInUrl() throws Exception
    {
        signIn(SCHOOL, "student");
        assertTrue(service.studentAvailable(LESSON));
        assertThrows(ServiceException.class, () -> service.openStudent(LESSON));
        when(probe.activeSession(CLASSROOM)).thenReturn(json.readTree(
                "{\"cls\":\"301\",\"book\":\"3a\",\"scope\":\"lesson\",\"id\":7}"));
        assertEquals("https://class.example.test/3a/?lesson=7", service.openStudent(LESSON));
        when(probe.activeSession(CLASSROOM)).thenReturn(json.readTree(
                "{\"cls\":\"302\",\"book\":\"3a\",\"scope\":\"lesson\",\"id\":7}"));
        assertThrows(ServiceException.class, () -> service.openStudent(LESSON));
    }

    @Test
    void examStateAndReservedStudentIdentitiesFailClosed()
    {
        when(exams.checkCurrentStudentExam()).thenReturn(Collections.singletonMap("hasExam", true));
        assertFalse(service.studentAvailable(LESSON));
        when(exams.checkCurrentStudentExam()).thenThrow(new ServiceException("抽测状态读取失败"));
        assertThrows(ServiceException.class, () -> service.openStudent(LESSON));
        student.setStudentNo("66");
        assertFalse(service.studentAvailable(LESSON));
        verifyNoInteractions(probe);
    }

    @Test
    void staleAcademicYearAndSameOriginDisableClassroom()
    {
        int currentYear = settings.getAcademicYear();
        settings.setAcademicYear(currentYear - 1);
        assertFalse(service.classroomAvailable(LESSON, entryYear, "1"));
        settings.setAcademicYear(currentYear);
        settings.setClassroomOrigin("https://PREVIEW.example.test:443/");
        assertFalse(service.classroomAvailable(LESSON, entryYear, "1"));
        assertEquals("https://preview.example.test/", service.openPreview(null, null));
    }

    @Test
    void validHttpOriginsIncludingSubpathsAreAcceptedAndNormalized()
    {
        assertEquals(URI.create("https://class.example.test/child/"),
                StudyCompanionService.origin("https://class.example.test/child"));
        assertEquals(URI.create("http://10.52.1.130/zhinengxueban/"),
                StudyCompanionService.origin("http://10.52.1.130:80/zhinengxueban"));
        assertNull(StudyCompanionService.origin("https://class.example.test/../secret"));
        assertNull(StudyCompanionService.origin("https://user:secret@class.example.test"));
        assertNull(StudyCompanionService.origin("https://class.example.test/?x=y"));
        assertNull(StudyCompanionService.origin("file:///tmp/x"));
        assertEquals(CLASSROOM, StudyCompanionService.origin("HTTPS://CLASS.example.test:443/"));
    }

    @Test
    void subpathOriginsSupportSeparatePreviewAndClassroomInstances()
    {
        settings.setPreviewOrigin("http://10.52.1.130/zhinengxueban");
        settings.setClassroomOrigin("http://10.52.1.130/zhinengxueban-class/");
        assertEquals("http://10.52.1.130/zhinengxueban/", service.openPreview(null, null));
        assertEquals("http://10.52.1.130/zhinengxueban/3a/?guest=1&lesson=7",
                service.openPreview(BOOK, "lesson-5"));
        assertTrue(service.classroomAvailable(LESSON, entryYear, "1"));
        URI classSubpath = URI.create("http://10.52.1.130/zhinengxueban-class/");
        when(probe.activeSession(classSubpath)).thenReturn(NullNode.getInstance());
        Map<String, Object> opened = service.openClassroom(LESSON, entryYear, "1");
        assertEquals("http://10.52.1.130/zhinengxueban-class/teacher.html", opened.get("url"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void allSchoolsPreviewAndAllPrimaryLessonsCoverOtherSchoolsAndUnlistedBooks()
    {
        settings.setAllSchoolsPreview(true);
        settings.setAllPrimaryLessons(true);
        settings.setPreviewOrigin("http://10.52.1.130/zhinengxueban/");

        BizTextbookBook book6b = new BizTextbookBook();
        book6b.setBookId(6L);
        book6b.setBookCode("xxkj-6-1-2026");
        book6b.setShortTitle("六下");
        book6b.setGrade(6);
        BizTextbookSection sec12 = new BizTextbookSection();
        sec12.setSectionKey("lesson-12");
        sec12.setKind("LESSON");
        sec12.setLessonNo(12);
        sec12.setTitle("无人机基础");
        when(textbooks.selectBookList()).thenReturn(Arrays.asList(mappedBook, book6b));
        when(textbooks.selectBookById(6L)).thenReturn(book6b);
        when(textbooks.selectSectionsByBookId(6L)).thenReturn(Collections.singletonList(sec12));

        signIn(99L, "teacher");
        Map<String, Object> cat = service.catalog();
        assertEquals(true, cat.get("preview"));
        assertEquals(false, cat.get("dashboard"));
        Map<Long, java.util.List<String>> books = (Map<Long, java.util.List<String>>) cat.get("books");
        assertEquals(Collections.singletonList("lesson-12"), books.get(6L));
        assertEquals("http://10.52.1.130/zhinengxueban/6b/?guest=1&lesson=12",
                service.openPreview(6L, "lesson-12"));
    }

    @Test
    void studentDirectPreviewOpensWithoutClassroomSession()
    {
        settings.setAllSchoolsPreview(true);
        settings.setAllPrimaryLessons(true);
        settings.setStudentDirectPreview(true);
        settings.setPreviewOrigin("http://10.52.1.130/zhinengxueban/");

        BizTextbookBook book5b = new BizTextbookBook();
        book5b.setBookId(5L);
        book5b.setBookCode("xxkj-5-1-2026");
        book5b.setShortTitle("五下");
        book5b.setGrade(5);
        BizTextbookSection sec3 = new BizTextbookSection();
        sec3.setSectionKey("lesson-3");
        sec3.setKind("LESSON");
        sec3.setLessonNo(3);
        sec3.setTitle("系统与模块");
        when(textbooks.selectBookById(5L)).thenReturn(book5b);
        when(textbooks.selectSectionsByBookId(5L)).thenReturn(Collections.singletonList(sec3));

        BizLesson otherLesson = new BizLesson();
        otherLesson.setDeptId(99L);
        otherLesson.setTextbookBookId(5L);
        otherLesson.setTextbookSectionKey("lesson-3");
        when(lessons.selectBizLessonByLessonId(88L)).thenReturn(otherLesson);
        when(assignments.selectCurrentLessonByClass(entryYear, "3", 99L)).thenReturn(88L);

        BizStudent otherStudent = new BizStudent();
        otherStudent.setEntryYear(entryYear);
        otherStudent.setClassCode("03");
        otherStudent.setStudentNo("12");
        when(students.selectBizStudentByUserId(USER)).thenReturn(otherStudent);

        signIn(99L, "student");
        assertTrue(service.studentAvailable(88L));
        assertEquals("http://10.52.1.130/zhinengxueban/5b/?guest=1&lesson=3",
                service.openStudent(88L));

        when(exams.checkCurrentStudentExam()).thenReturn(Collections.singletonMap("hasExam", true));
        assertFalse(service.studentAvailable(88L));
    }

    private void signIn(Long deptId, String... roleKeys)
    {
        SysUser user = new SysUser();
        user.setUserId(USER);
        user.setDeptId(deptId);
        java.util.List<SysRole> roles = new java.util.ArrayList<>();
        for (String key : roleKeys)
        {
            SysRole role = new SysRole();
            role.setRoleKey(key);
            roles.add(role);
        }
        user.setRoles(roles);
        LoginUser login = new LoginUser(USER, deptId, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null));
    }
}
