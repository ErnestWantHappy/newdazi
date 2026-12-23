package com.ruoyi.business.controller;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.business.domain.BizQuestionContext;
import com.ruoyi.business.service.QuestionContextService;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;

/**
 * 题库共用情境管理接口
 */
@RestController
@RequestMapping("/business/question/contexts")
public class QuestionContextController extends BaseController
{
    @Autowired
    private QuestionContextService contextService;

    @PreAuthorize("@ss.hasPermi('business:question:query')")
    @GetMapping("/{contextId}")
    public AjaxResult detail(@PathVariable Long contextId)
    {
        return success(contextService.getDetail(contextId));
    }

    @PreAuthorize("@ss.hasPermi('business:question:edit')")
    @Log(title = "题库共用情境", businessType = BusinessType.UPDATE)
    @PutMapping("/{contextId}")
    public AjaxResult update(@PathVariable Long contextId, @RequestBody BizQuestionContext context)
    {
        return success(contextService.updateContext(contextId, context));
    }

    @PreAuthorize("@ss.hasPermi('business:question:edit')")
    @Log(title = "绑定题目到情境", businessType = BusinessType.UPDATE)
    @PostMapping("/bind")
    public AjaxResult bind(@RequestBody QuestionContextService.BindRequest request)
    {
        return success(contextService.bindQuestions(request));
    }

    @PreAuthorize("@ss.hasPermi('business:question:edit')")
    @Log(title = "解除题目情境绑定", businessType = BusinessType.UPDATE)
    @PostMapping("/unbind")
    public AjaxResult unbind(@RequestBody List<Long> questionIds)
    {
        contextService.unbindQuestions(questionIds);
        return success();
    }
}
