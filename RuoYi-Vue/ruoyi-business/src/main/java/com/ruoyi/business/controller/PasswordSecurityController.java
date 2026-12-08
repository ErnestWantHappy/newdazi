package com.ruoyi.business.controller;

import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.business.service.PasswordSecurityService;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.StringUtils;

/** 教师端学生密码安全：班级自助改密锁、审计和疑似批量改密事件。 */
@RestController
@RequestMapping("/business/password-security")
@PreAuthorize("@ss.hasAnyRoles('admin,teacher')")
public class PasswordSecurityController extends BaseController
{
    @Autowired private PasswordSecurityService service;

    @GetMapping("/summary")
    public AjaxResult summary()
    {
        return success(service.summary());
    }

    @GetMapping("/class-policies")
    public AjaxResult classPolicies()
    {
        return success(service.managedClassPolicies());
    }

    @GetMapping("/class-policy")
    public AjaxResult classPolicy(@RequestParam String entryYear, @RequestParam String classCode)
    {
        return success(service.classPolicy(entryYear, classCode));
    }

    @PutMapping("/class-policy")
    public AjaxResult updateClassPolicy(@RequestBody Map<String, Object> body)
    {
        String entryYear = requiredText(body, "entryYear", "请选择入学年份");
        String classCode = requiredText(body, "classCode", "请选择班级");
        Object lockedValue = body == null ? null : body.get("locked");
        boolean locked = lockedValue instanceof Boolean
                ? (Boolean) lockedValue
                : "1".equals(String.valueOf(lockedValue)) || "true".equalsIgnoreCase(String.valueOf(lockedValue));
        return success(service.setClassPolicy(entryYear, classCode, locked));
    }

    @GetMapping("/events")
    public AjaxResult events(@RequestParam(defaultValue = "30") int limit)
    {
        return success(service.events(limit));
    }

    @PostMapping("/events/{eventId}/read")
    public AjaxResult read(@PathVariable Long eventId)
    {
        service.markRead(eventId);
        return success();
    }

    @PostMapping("/events/{eventId}/handle")
    public AjaxResult handle(@PathVariable Long eventId, @RequestBody(required = false) Map<String, Object> body)
    {
        Object note = body == null ? null : body.get("note");
        service.handle(eventId, note == null ? null : String.valueOf(note));
        return success();
    }

    @GetMapping("/audits")
    public AjaxResult audits(@RequestParam(defaultValue = "50") int limit)
    {
        return success(service.audits(limit));
    }

    private String requiredText(Map<String, Object> body, String key, String message)
    {
        Object value = body == null ? null : body.get(key);
        if (value == null || StringUtils.isBlank(String.valueOf(value)))
        {
            throw new ServiceException(message);
        }
        return String.valueOf(value).trim();
    }
}
