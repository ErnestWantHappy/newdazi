package com.ruoyi.business.controller;

import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.service.TypingRankService;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;

/** 学生端课堂打字实时榜：只读取本人当前班级和当前课程。 */
@RestController
@RequestMapping("/business/student/typing-rank")
@PreAuthorize("@studentSs.isStudent()")
public class TypingRankStudentController extends BaseController
{
    @Autowired private TypingRankService service;
    @Autowired private BizStudentMapper studentMapper;

    @PostMapping("/start")
    public AjaxResult start(@RequestBody Map<String, Object> request)
    {
        BizStudent student = currentStudent();
        return success(service.start(student, requiredLong(request, "lessonId"), requiredLong(request, "questionId")));
    }

    @PostMapping("/report")
    public AjaxResult report(@RequestBody Map<String, Object> request)
    {
        BizStudent student = currentStudent();
        String answer = request == null || request.get("answer") == null
                ? "" : String.valueOf(request.get("answer"));
        return success(service.report(student, requiredLong(request, "lessonId"),
                requiredLong(request, "questionId"), answer));
    }

    @GetMapping("/snapshot")
    public AjaxResult snapshot(@RequestParam Long lessonId, @RequestParam Long questionId)
    {
        return success(service.snapshot(currentStudent(), lessonId, questionId));
    }

    private BizStudent currentStudent()
    {
        BizStudent student = studentMapper.selectBizStudentByUserId(SecurityUtils.getUserId());
        if (student == null) throw new ServiceException("您不是学生用户");
        return student;
    }

    private Long requiredLong(Map<String, Object> request, String key)
    {
        Object value = request == null ? null : request.get(key);
        if (value == null) throw new ServiceException("缺少参数：" + key);
        try {
            long parsed = Long.parseLong(String.valueOf(value).trim());
            if (parsed <= 0) throw new NumberFormatException();
            return parsed;
        } catch (NumberFormatException e) {
            throw new ServiceException("参数格式不正确：" + key);
        }
    }
}
