package com.ruoyi.business.controller;

import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.business.service.TypingRankService;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;

/** 教师在课堂监控里按班开关打字实时榜。 */
@RestController
@RequestMapping("/business/classroom/typing-rank")
public class TypingRankTeacherController extends BaseController
{
    @Autowired private TypingRankService service;

    @PreAuthorize("@ss.hasPermi('business:teacherClass:list')")
    @GetMapping
    public AjaxResult get(@RequestParam Long lessonId,
                          @RequestParam String entryYear,
                          @RequestParam String classCode)
    {
        return success(service.teacherSetting(
                SecurityUtils.getUserId(), SecurityUtils.getDeptId(), lessonId, entryYear, classCode));
    }

    @PreAuthorize("@ss.hasAnyPermi('business:teacherClass:edit,business:teacherClass:add')")
    @PutMapping
    public AjaxResult update(@RequestBody Map<String, Object> request)
    {
        if (request == null) throw new ServiceException("参数不完整");
        Long lessonId = parseLong(request.get("lessonId"), "课程参数不正确");
        String entryYear = text(request.get("entryYear"), "请选择年级");
        String classCode = text(request.get("classCode"), "请选择班级");
        Object enabledValue = request.get("enabled");
        if (!(enabledValue instanceof Boolean)) throw new ServiceException("请选择开启或关闭");
        return success(service.updateTeacherSetting(SecurityUtils.getUserId(), SecurityUtils.getDeptId(),
                lessonId, entryYear, classCode, (Boolean) enabledValue));
    }

    private Long parseLong(Object value, String message)
    {
        try {
            long parsed = Long.parseLong(String.valueOf(value).trim());
            if (parsed <= 0) throw new NumberFormatException();
            return parsed;
        } catch (Exception e) {
            throw new ServiceException(message);
        }
    }

    private String text(Object value, String message)
    {
        String text = value == null ? "" : String.valueOf(value).trim();
        if (text.isEmpty() || "null".equalsIgnoreCase(text)) throw new ServiceException(message);
        return text;
    }
}
