package com.ruoyi.business.controller;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.service.ClassroomGuardService;
import com.ruoyi.business.service.GuideSheetAccessService;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;

/** 教师确认本节机位、学生申请换机和课堂拦截记录。 */
@RestController
@RequestMapping("/business/classroom-guard")
public class ClassroomGuardController
{
    @Autowired private ClassroomGuardService service;
    @Autowired private GuideSheetAccessService access;

    @PreAuthorize("@ss.hasRole('teacher') or @ss.hasRole('admin')")
    @GetMapping("/overview")
    public AjaxResult overview(@RequestParam Long lessonId,
                               @RequestParam String entryYear,
                               @RequestParam String classCode,
                               @RequestParam(required = false) String roomName) throws Exception
    {
        return AjaxResult.success(service.overview(lessonId, entryYear, classCode, roomName));
    }

    @PreAuthorize("@ss.hasRole('teacher') or @ss.hasRole('admin')")
    @PostMapping("/confirm")
    public AjaxResult confirm(@RequestBody ConfirmRequest request) throws Exception
    {
        return AjaxResult.success(service.confirm(request.lessonId, request.entryYear,
                request.classCode, request.roomName, request.students));
    }

    @PreAuthorize("@ss.hasRole('teacher') or @ss.hasRole('admin')")
    @PostMapping("/disable")
    public AjaxResult disable(@RequestBody ScopeRequest request)
    {
        service.disable(request.lessonId, request.entryYear, request.classCode);
        return AjaxResult.success("本节课机位保护已关闭");
    }

    @PreAuthorize("@ss.hasRole('teacher') or @ss.hasRole('admin')")
    @GetMapping("/requests")
    public AjaxResult requests(@RequestParam Long lessonId,
                               @RequestParam String entryYear,
                               @RequestParam String classCode)
    {
        return AjaxResult.success(service.requests(lessonId, entryYear, classCode));
    }

    @PreAuthorize("@ss.hasRole('teacher') or @ss.hasRole('admin')")
    @PostMapping("/requests/{requestId}/resolve")
    public AjaxResult resolve(@PathVariable Long requestId, @RequestBody ResolveRequest request)
    {
        return AjaxResult.success(service.resolveRequest(
                requestId, Boolean.TRUE.equals(request.approve), request.note));
    }

    @PreAuthorize("@ss.hasRole('teacher') or @ss.hasRole('admin')")
    @GetMapping("/logs")
    public AjaxResult logs(@RequestParam Long lessonId,
                           @RequestParam String entryYear,
                           @RequestParam String classCode)
    {
        return AjaxResult.success(service.logs(lessonId, entryYear, classCode));
    }

    @PreAuthorize("@studentSs.isStudent()")
    @GetMapping("/student/status")
    public AjaxResult studentStatus(@RequestParam(required = false) Long lessonId)
    {
        BizStudent student = access.requireCurrentStudent();
        return AjaxResult.success(lessonId == null
                ? service.stateForCurrentLesson(student)
                : service.stateForStudent(student, lessonId));
    }

    @PreAuthorize("@studentSs.isStudent()")
    @PostMapping("/student/request")
    public AjaxResult requestSwitch(@RequestBody StudentRequest request) throws Exception
    {
        if (request == null || request.lessonId == null)
        {
            throw new ServiceException("课程不能为空");
        }
        BizStudent student = access.requireCurrentStudent();
        return AjaxResult.success(service.requestSwitch(student, request.lessonId, request.reason));
    }

    public static class ScopeRequest
    {
        public Long lessonId;
        public String entryYear;
        public String classCode;
    }

    public static class ConfirmRequest extends ScopeRequest
    {
        public String roomName;
        public List<Map<String, Object>> students;
    }

    public static class ResolveRequest
    {
        public Boolean approve;
        public String note;
    }

    public static class StudentRequest
    {
        public Long lessonId;
        public String reason;
    }
}
