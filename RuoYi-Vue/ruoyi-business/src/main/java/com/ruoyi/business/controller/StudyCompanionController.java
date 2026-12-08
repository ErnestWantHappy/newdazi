package com.ruoyi.business.controller;

import java.util.Collections;
import com.ruoyi.business.service.StudyCompanionService;
import com.ruoyi.common.core.domain.AjaxResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/business/companion")
public class StudyCompanionController
{
    private final StudyCompanionService companion;

    public StudyCompanionController(StudyCompanionService companion)
    {
        this.companion = companion;
    }

    @PreAuthorize("@ss.hasAnyRoles('admin,teacher,researcher')")
    @GetMapping("/catalog")
    public AjaxResult catalog()
    {
        return AjaxResult.success(companion.catalog());
    }

    @PreAuthorize("@ss.hasAnyRoles('admin,teacher,researcher')")
    @GetMapping("/preview")
    public AjaxResult preview(@RequestParam(required = false) Long bookId,
            @RequestParam(required = false) String sectionKey)
    {
        return link(companion.openPreview(bookId, sectionKey));
    }

    @PreAuthorize("@ss.hasRole('teacher') and @ss.hasPermi('business:teacherClass:list')")
    @GetMapping("/dashboard")
    public AjaxResult dashboard()
    {
        return link(companion.openDashboard());
    }

    @PreAuthorize("@studentSs.isStudent()")
    @GetMapping("/student")
    public AjaxResult student(@RequestParam Long lessonId, @RequestParam(defaultValue = "false") boolean open)
    {
        return open ? link(companion.openStudent(lessonId)) : AjaxResult.success(companion.studentAvailable(lessonId));
    }

    @PreAuthorize("@ss.hasRole('teacher') and @ss.hasPermi('business:teacherClass:list')")
    @GetMapping("/classroom")
    public AjaxResult classroom(@RequestParam Long lessonId, @RequestParam String entryYear,
            @RequestParam String classCode, @RequestParam(defaultValue = "false") boolean open)
    {
        return open ? AjaxResult.success(companion.openClassroom(lessonId, entryYear, classCode))
                : AjaxResult.success(companion.classroomAvailable(lessonId, entryYear, classCode));
    }

    private AjaxResult link(String url)
    {
        return AjaxResult.success(Collections.singletonMap("url", url));
    }
}
