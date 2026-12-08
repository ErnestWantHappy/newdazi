package com.ruoyi.business.service;

import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.fasterxml.jackson.databind.JsonNode;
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
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.framework.web.service.PermissionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class StudyCompanionService
{
    private static final Logger log = LoggerFactory.getLogger(StudyCompanionService.class);
    private static final Pattern BOOK_CODE = Pattern.compile("xxkj-([3-6])-([01])-2026");
    private static final Pattern LESSON_KEY = Pattern.compile("lesson-([1-9][0-9]*)");
    private static final List<String> DEMO_CLASSES = Arrays.asList("345", "456", "567", "678");

    private final StudyCompanionProperties settings;
    private final StudyCompanionProbe probe;
    private final BizTextbookMapper textbookMapper;
    private final BizLessonMapper lessonMapper;
    private final BizLessonAssignmentMapper assignments;
    private final BizStudentMapper students;
    private final ClassGroupingMapper classGrouping;
    private final ICountyExamService exams;
    private final PermissionService permissions;

    public StudyCompanionService(StudyCompanionProperties settings, StudyCompanionProbe probe,
            BizTextbookMapper textbookMapper, BizLessonMapper lessonMapper, BizLessonAssignmentMapper assignments,
            BizStudentMapper students, ClassGroupingMapper classGrouping, ICountyExamService exams,
            PermissionService permissions)
    {
        this.settings = settings;
        this.probe = probe;
        this.textbookMapper = textbookMapper;
        this.lessonMapper = lessonMapper;
        this.assignments = assignments;
        this.students = students;
        this.classGrouping = classGrouping;
        this.exams = exams;
        this.permissions = permissions;
    }

    public Map<String, Object> catalog()
    {
        boolean preview = previewOrigin() != null;
        boolean dashboard = pilotClass() != null && managesPilotClass();
        Map<Long, List<String>> books = new LinkedHashMap<>();
        if (preview || dashboard)
        {
            for (BizTextbookBook book : textbookMapper.selectBookList())
            {
                if (bookKey(book) == null) continue;
                List<String> sections = new ArrayList<>();
                if (preview)
                {
                    for (BizTextbookSection section : textbookMapper.selectSectionsByBookId(book.getBookId()))
                    {
                        if (mappedLesson(book, section) != null) sections.add(section.getSectionKey());
                    }
                }
                if (!sections.isEmpty()) books.put(book.getBookId(), sections);
            }
        }
        Map<String, Object> options = new HashMap<>();
        options.put("preview", preview);
        options.put("dashboard", dashboard);
        options.put("books", books);
        return options;
    }

    public String openPreview(Long bookId, String sectionKey)
    {
        URI origin = previewOrigin();
        if (origin == null) throw unavailable();
        String path = "";
        if (bookId != null)
        {
            BizTextbookBook book = textbookMapper.selectBookById(bookId);
            String bookKey = bookKey(book);
            if (bookKey == null) throw unavailable();
            path = bookKey + "/?guest=1";
            if (sectionKey != null)
            {
                Integer lesson = findMappedLesson(book, sectionKey);
                if (lesson == null) throw unavailable();
                path += "&lesson=" + lesson;
            }
        }
        else if (sectionKey != null)
        {
            throw unavailable();
        }
        probe.requireHealthy(origin);
        audit("preview", null, null);
        return origin.resolve(path).toString();
    }

    public String openDashboard()
    {
        String pilotClass = pilotClass();
        if (pilotClass == null || !managesPilotClass()) throw unavailable();
        URI origin = classroomOrigin();
        probe.requireHealthy(origin);
        audit("dashboard", null, pilotClass);
        return origin.resolve("teacher.html").toString();
    }

    public boolean studentAvailable(Long lessonId)
    {
        return studentTarget(lessonId) != null;
    }

    public String openStudent(Long lessonId)
    {
        Target target = studentTarget(lessonId);
        if (target == null) throw unavailable();
        if (settings.isStudentDirectPreview())
        {
            URI origin = previewOrigin();
            if (origin == null) throw unavailable();
            probe.requireHealthy(origin);
            audit("student", lessonId, target.classCode);
            return origin.resolve(target.bookKey + "/?guest=1&lesson=" + target.lesson).toString();
        }
        URI origin = classroomOrigin();
        JsonNode active = probe.activeSession(origin);
        if (!target.matches(active))
        {
            throw new ServiceException("老师尚未在学伴开启本班本节课，请先留在当前课程");
        }
        audit("student", lessonId, target.classCode);
        return origin.resolve(target.bookKey + "/?lesson=" + target.lesson).toString();
    }

    public boolean classroomAvailable(Long lessonId, String entryYear, String classCode)
    {
        return teacherTarget(lessonId, entryYear, classCode) != null;
    }

    public Map<String, Object> openClassroom(Long lessonId, String entryYear, String classCode)
    {
        Target target = teacherTarget(lessonId, entryYear, classCode);
        if (target == null) throw unavailable();
        URI origin = classroomOrigin();
        JsonNode active = probe.activeSession(origin);
        if (!active.isNull())
        {
            String activeClass = active.path("cls").asText();
            String label = activeClass.matches("[3-6][0-9]{2}") ? activeClass + "班" : "其他课堂";
            throw new ServiceException("学伴正在供" + label + "使用，请返回原上课标签页或等当前课堂结束");
        }
        audit("classroom", lessonId, target.classCode);
        Map<String, Object> result = new HashMap<>();
        result.put("url", origin.resolve("teacher.html").toString());
        result.put("classCode", target.classCode);
        result.put("volume", target.volume);
        result.put("lesson", target.lesson);
        return result;
    }

    private Target studentTarget(Long lessonId)
    {
        if (settings.isStudentDirectPreview())
        {
            return directPreviewStudentTarget(lessonId);
        }
        String companionClass = pilotClass();
        if (companionClass == null) return null;
        BizStudent student = students.selectBizStudentByUserId(SecurityUtils.getUserId());
        if (student == null || !isPilotClass(student.getEntryYear(), student.getClassCode())) return null;
        Integer studentNo = classOrStudentNumber(student.getStudentNo());
        if (studentNo == null || studentNo == 66) return null;
        Target target = currentTarget(lessonId, settings.getEntryYear(), canonicalClassCode(), companionClass);
        if (target == null) return null;
        Map<String, Object> exam = exams.checkCurrentStudentExam();
        return Boolean.FALSE.equals(exam.get("hasExam")) || Boolean.TRUE.equals(exam.get("ended")) ? target : null;
    }

    private Target directPreviewStudentTarget(Long lessonId)
    {
        if (previewOrigin() == null || lessonId == null) return null;
        Long deptId = SecurityUtils.getDeptId();
        if (deptId == null) return null;
        BizStudent student = students.selectBizStudentByUserId(SecurityUtils.getUserId());
        if (student == null || student.getEntryYear() == null) return null;
        Integer classNumber = classOrStudentNumber(student.getClassCode());
        if (classNumber == null) return null;
        String classCode = String.valueOf(classNumber);
        if (!lessonId.equals(assignments.selectCurrentLessonByClass(student.getEntryYear(), classCode, deptId)))
        {
            return null;
        }
        BizLesson lesson = lessonMapper.selectBizLessonByLessonId(lessonId);
        if (lesson == null || !deptId.equals(lesson.getDeptId()) || lesson.getTextbookBookId() == null)
        {
            return null;
        }
        BizTextbookBook book = textbookMapper.selectBookById(lesson.getTextbookBookId());
        String bookKey = bookKey(book);
        if (bookKey == null) return null;
        Integer mapped = findMappedLesson(book, lesson.getTextbookSectionKey());
        if (mapped == null) return null;
        Map<String, Object> exam = exams.checkCurrentStudentExam();
        return Boolean.FALSE.equals(exam.get("hasExam")) || Boolean.TRUE.equals(exam.get("ended"))
                ? new Target(bookKey, book.getShortTitle(), mapped, classCode)
                : null;
    }

    private Target teacherTarget(Long lessonId, String entryYear, String classCode)
    {
        String companionClass = pilotClass();
        if (companionClass == null || !isPilotClass(entryYear, classCode) || !managesPilotClass()) return null;
        return currentTarget(lessonId, settings.getEntryYear(), canonicalClassCode(), companionClass);
    }

    private Target currentTarget(Long lessonId, String entryYear, String classCode, String companionClass)
    {
        if (lessonId == null || !lessonId.equals(assignments.selectCurrentLessonByClass(entryYear, classCode, settings.getDeptId())))
        {
            return null;
        }
        BizLesson lesson = lessonMapper.selectBizLessonByLessonId(lessonId);
        if (lesson == null || !settings.getDeptId().equals(lesson.getDeptId()) || lesson.getTextbookBookId() == null)
        {
            return null;
        }
        BizTextbookBook book = textbookMapper.selectBookById(lesson.getTextbookBookId());
        String bookKey = bookKey(book);
        if (bookKey == null || bookKey.charAt(0) != companionClass.charAt(0)) return null;
        Integer mapped = findMappedLesson(book, lesson.getTextbookSectionKey());
        return mapped == null ? null : new Target(bookKey, book.getShortTitle(), mapped, companionClass);
    }

    private boolean managesPilotClass()
    {
        List<com.ruoyi.common.core.domain.entity.SysRole> roles = SecurityUtils.getLoginUser().getUser().getRoles();
        return roles != null && roles.stream().anyMatch(role -> "teacher".equals(role.getRoleKey()))
                && permissions.hasPermi("business:teacherClass:list")
                && classGrouping.countManagedClass(SecurityUtils.getUserId(), settings.getDeptId(),
                        settings.getEntryYear(), canonicalClassCode()) > 0;
    }

    private boolean isPilotClass(String entryYear, String classCode)
    {
        return Objects.equals(settings.getEntryYear(), entryYear)
                && Objects.equals(classOrStudentNumber(settings.getClassCode()), classOrStudentNumber(classCode));
    }

    private String canonicalClassCode()
    {
        return String.valueOf(classOrStudentNumber(settings.getClassCode()));
    }

    private String pilotClass()
    {
        if (classroomOrigin() == null) return null;
        LocalDate today = LocalDate.now();
        if (!Integer.valueOf(AcademicYearUtils.resolveAcademicStartYear(today)).equals(settings.getAcademicYear())) return null;
        Integer classNumber = classOrStudentNumber(settings.getClassCode());
        if (classNumber == null || classNumber == 50) return null;
        try
        {
            int grade = AcademicYearUtils.resolveAbsoluteGrade(settings.getEntryYear(), AcademicYearUtils.PRIMARY_SCHOOL, today);
            if (grade < 3) return null;
            String companionClass = String.format(Locale.ROOT, "%d%02d", grade, classNumber);
            return DEMO_CLASSES.contains(companionClass) ? null : companionClass;
        }
        catch (IllegalArgumentException e)
        {
            return null;
        }
    }

    private Integer findMappedLesson(BizTextbookBook book, String sectionKey)
    {
        if (sectionKey == null) return null;
        for (BizTextbookSection section : textbookMapper.selectSectionsByBookId(book.getBookId()))
        {
            if (sectionKey.equals(section.getSectionKey())) return mappedLesson(book, section);
        }
        return null;
    }

    Integer mappedLesson(BizTextbookBook book, BizTextbookSection section)
    {
        if (!"LESSON".equals(section.getKind()) || section.getTitle() == null) return null;
        Integer result = null;
        boolean matchedKey = false;
        for (LessonMapping mapping : settings.getLessons())
        {
            if (!Objects.equals(book.getBookCode(), mapping.getBookCode())
                    || !Objects.equals(section.getSectionKey(), mapping.getSectionKey())) continue;
            matchedKey = true;
            Integer candidate = mapping.getCompanionLesson();
            if (result != null || candidate == null || candidate < 1 || candidate > 18
                    || !section.getTitle().equals(mapping.getTitle())) return null;
            result = candidate;
        }
        if (matchedKey) return result;
        if (settings.isAllPrimaryLessons() && bookKey(book) != null)
        {
            Integer candidate = section.getLessonNo();
            if (candidate == null && section.getSectionKey() != null)
            {
                Matcher matcher = LESSON_KEY.matcher(section.getSectionKey());
                if (matcher.matches()) candidate = Integer.valueOf(matcher.group(1));
            }
            if (candidate != null && candidate >= 1 && candidate <= 18) return candidate;
        }
        return null;
    }

    static String bookKey(BizTextbookBook book)
    {
        if (book == null || book.getBookCode() == null) return null;
        Matcher match = BOOK_CODE.matcher(book.getBookCode());
        if (!match.matches() || !Integer.valueOf(match.group(1)).equals(book.getGrade())) return null;
        return match.group(1) + ("0".equals(match.group(2)) ? "a" : "b");
    }

    private URI previewOrigin()
    {
        return (settings.isEnabled() && (settings.isAllSchoolsPreview() || inPilotSchool()))
                ? origin(settings.getPreviewOrigin())
                : null;
    }

    private URI classroomOrigin()
    {
        if (!inPilotSchool()) return null;
        URI classroom = origin(settings.getClassroomOrigin());
        return Objects.equals(classroom, origin(settings.getPreviewOrigin())) ? null : classroom;
    }

    private boolean inPilotSchool()
    {
        return settings.isEnabled() && settings.getDeptId() != null && settings.getDeptId().equals(SecurityUtils.getDeptId());
    }

    static URI origin(String value)
    {
        if (value == null) return null;
        try
        {
            URI uri = URI.create(value.trim());
            String scheme = uri.getScheme();
            int port = uri.getPort();
            if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || port == 0 || port > 65535) return null;
            String rawPath = uri.getRawPath();
            String normalizedPath = "/";
            if (rawPath != null && !rawPath.isEmpty() && !"/".equals(rawPath))
            {
                for (int i = 0; i < rawPath.length(); i++)
                {
                    char ch = rawPath.charAt(i);
                    if (ch <= 0x20 || ch == 0x7f || ch == '\\') return null;
                }
                for (String segment : rawPath.split("/", -1))
                {
                    if ("..".equals(segment) || ".".equals(segment)) return null;
                }
                normalizedPath = rawPath.endsWith("/") ? rawPath : rawPath + "/";
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (port == ("https".equals(scheme) ? 443 : 80)) port = -1;
            return URI.create(scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT)
                    + (port == -1 ? "" : ":" + port) + normalizedPath);
        }
        catch (IllegalArgumentException e)
        {
            return null;
        }
    }

    private static Integer classOrStudentNumber(String raw)
    {
        if (raw == null || !raw.matches("[0-9]{1,2}")) return null;
        int number = Integer.parseInt(raw);
        return number == 0 ? null : number;
    }

    private void audit(String scene, Long lessonId, String companionClass)
    {
        Long deptId = SecurityUtils.getDeptId();
        log.info("智能学伴入口 scene={} userId={} deptId={} class={} lessonId={}",
                scene, SecurityUtils.getUserId(), deptId != null ? deptId : settings.getDeptId(),
                companionClass, lessonId);
    }

    private ServiceException unavailable()
    {
        return new ServiceException("当前没有可用的智能学伴入口，请刷新页面或核对当前课程");
    }

    private static class Target
    {
        private final String bookKey;
        private final String volume;
        private final int lesson;
        private final String classCode;

        Target(String bookKey, String volume, int lesson, String classCode)
        {
            this.bookKey = bookKey;
            this.volume = volume;
            this.lesson = lesson;
            this.classCode = classCode;
        }

        boolean matches(JsonNode active)
        {
            return classCode.equals(active.path("cls").asText()) && bookKey.equals(active.path("book").asText())
                    && "lesson".equals(active.path("scope").asText()) && lesson == active.path("id").asInt(-1);
        }
    }
}
