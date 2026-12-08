package com.ruoyi.business.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 独立学伴试点。地址和已验收的课次由部署方配置。 */
@Component
@ConfigurationProperties(prefix = "companion")
public class StudyCompanionProperties
{
    private boolean enabled;
    private boolean allSchoolsPreview;
    private boolean allPrimaryLessons;
    private boolean studentDirectPreview;
    private Long deptId;
    private String previewOrigin;
    private String classroomOrigin;
    private Integer academicYear;
    private String entryYear;
    private String classCode;
    private List<LessonMapping> lessons = new ArrayList<>();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isAllSchoolsPreview() { return allSchoolsPreview; }
    public void setAllSchoolsPreview(boolean allSchoolsPreview) { this.allSchoolsPreview = allSchoolsPreview; }
    public boolean isAllPrimaryLessons() { return allPrimaryLessons; }
    public void setAllPrimaryLessons(boolean allPrimaryLessons) { this.allPrimaryLessons = allPrimaryLessons; }
    public boolean isStudentDirectPreview() { return studentDirectPreview; }
    public void setStudentDirectPreview(boolean studentDirectPreview) { this.studentDirectPreview = studentDirectPreview; }
    public Long getDeptId() { return deptId; }
    public void setDeptId(Long deptId) { this.deptId = deptId; }
    public String getPreviewOrigin() { return previewOrigin; }
    public void setPreviewOrigin(String previewOrigin) { this.previewOrigin = previewOrigin; }
    public String getClassroomOrigin() { return classroomOrigin; }
    public void setClassroomOrigin(String classroomOrigin) { this.classroomOrigin = classroomOrigin; }
    public Integer getAcademicYear() { return academicYear; }
    public void setAcademicYear(Integer academicYear) { this.academicYear = academicYear; }
    public String getEntryYear() { return entryYear; }
    public void setEntryYear(String entryYear) { this.entryYear = entryYear; }
    public String getClassCode() { return classCode; }
    public void setClassCode(String classCode) { this.classCode = classCode; }
    public List<LessonMapping> getLessons() { return lessons; }
    public void setLessons(List<LessonMapping> lessons) { this.lessons = lessons; }

    public static class LessonMapping
    {
        private String bookCode;
        private String sectionKey;
        private String title;
        private Integer companionLesson;

        public String getBookCode() { return bookCode; }
        public void setBookCode(String bookCode) { this.bookCode = bookCode; }
        public String getSectionKey() { return sectionKey; }
        public void setSectionKey(String sectionKey) { this.sectionKey = sectionKey; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public Integer getCompanionLesson() { return companionLesson; }
        public void setCompanionLesson(Integer companionLesson) { this.companionLesson = companionLesson; }
    }
}
