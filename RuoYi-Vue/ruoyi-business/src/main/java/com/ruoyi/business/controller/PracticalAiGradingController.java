package com.ruoyi.business.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.business.domain.PracticalAiJob;
import com.ruoyi.business.domain.TeacherAiConfig;
import com.ruoyi.business.domain.AiModelPrice;
import com.ruoyi.business.domain.dto.PracticalAiJobRequest;
import com.ruoyi.business.domain.dto.PracticalAiApplyRequest;
import com.ruoyi.business.domain.dto.TeacherAiConfigRequest;
import com.ruoyi.business.domain.dto.AiModelPriceRequest;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.business.domain.vo.PracticalSubmissionVo;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
import com.ruoyi.business.mapper.BizStudentAnswerMapper;
import com.ruoyi.business.service.GuideSheetAccessService;
import com.ruoyi.business.service.PracticalAiJobService;
import com.ruoyi.business.service.PracticalAiReferenceAnswerService;
import com.ruoyi.business.service.PracticalAiSuggestionApplyService;
import com.ruoyi.business.service.PracticalArtifactService;
import com.ruoyi.business.service.TeacherAiConfigService;
import com.ruoyi.business.service.AiModelPricingService;
import com.ruoyi.business.service.LessonClassQuestionBindingService;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;

/** 教师配置个人模型并创建、查看、控制班级 AI 建议任务。 */
@RestController
@RequestMapping("/business/teacher/grading/ai")
@PreAuthorize("@ss.hasRole('teacher') or @ss.hasRole('admin')")
public class PracticalAiGradingController extends BaseController
{
    @Autowired private TeacherAiConfigService configService;
    @Autowired private PracticalAiJobService jobService;
    @Autowired private GuideSheetAccessService accessService;
    @Autowired private BizLessonQuestionMapper lessonQuestionMapper;
    @Autowired private BizStudentAnswerMapper answerMapper;
    @Autowired private PracticalArtifactService artifactService;
    @Autowired private PracticalAiReferenceAnswerService referenceAnswerService;
    @Autowired private PracticalAiSuggestionApplyService suggestionApplyService;
    @Autowired private AiModelPricingService pricingService;
    @Autowired private LessonClassQuestionBindingService lessonClassQuestionBindingService;

    @GetMapping("/config")
    public AjaxResult config()
    {
        TeacherAiConfig config = configService.status(SecurityUtils.getUserId());
        Map<String, Object> status = new LinkedHashMap<String, Object>();
        status.put("configured", config != null);
        status.put("masterKeyConfigured", configService.isMasterKeyConfigured());
        status.put("providerCode", config == null ? "QWEN" : config.getProviderCode());
        status.put("modelName", config == null ? TeacherAiConfigService.DEFAULT_MODEL : config.getModelName());
        status.put("apiKeyHint", config == null ? null : config.getApiKeyHint());
        status.put("enabled", config != null && Boolean.TRUE.equals(config.getEnabled()));
        status.put("modelOptions", com.ruoyi.business.service.PracticalVisionModelCatalog.options());
        List<Map<String, String>> savedProviders = new java.util.ArrayList<Map<String, String>>();
        for (com.ruoyi.business.domain.TeacherAiProviderKey key : configService.savedProviders(SecurityUtils.getUserId()))
        {
            Map<String, String> saved = new LinkedHashMap<String, String>();
            saved.put("providerCode", key.getProviderCode());
            saved.put("modelName", key.getModelName());
            saved.put("apiKeyHint", key.getApiKeyHint());
            savedProviders.add(saved);
        }
        status.put("savedProviders", savedProviders);
        status.put("modelPrice", pricingService.describe(config == null || config.getProviderCode() == null
                ? "QWEN" : config.getProviderCode(),
                config == null ? TeacherAiConfigService.DEFAULT_MODEL : config.getModelName()));
        return AjaxResult.success(status);
    }

    @GetMapping("/model-prices")
    public AjaxResult modelPrices()
    {
        List<Map<String, Object>> result = new java.util.ArrayList<Map<String, Object>>();
        for (AiModelPrice price : pricingService.list())
            result.add(pricingService.describe(price.getProviderCode(), price.getModelName()));
        return AjaxResult.success(result);
    }

    @PutMapping("/model-prices/{modelName}")
    @PreAuthorize("@ss.hasRole('admin')")
    public AjaxResult updateModelPrice(@PathVariable String modelName,
                                       @RequestBody AiModelPriceRequest request)
    {
        return AjaxResult.success("模型参考价已更新",
                pricingService.update(modelName, request, SecurityUtils.getUsername()));
    }

    @PutMapping("/model-prices/{providerCode}/{modelName}")
    @PreAuthorize("@ss.hasRole('admin')")
    public AjaxResult updateProviderModelPrice(@PathVariable String providerCode, @PathVariable String modelName,
                                               @RequestBody AiModelPriceRequest request)
    {
        return AjaxResult.success("模型参考价已更新",
                pricingService.update(providerCode, modelName, request, SecurityUtils.getUsername()));
    }

    @PutMapping("/config")
    public AjaxResult saveConfig(@RequestBody TeacherAiConfigRequest request)
    {
        TeacherAiConfig saved = configService.save(SecurityUtils.getUserId(), request);
        return AjaxResult.success("API Key 已加密保存", saved.getApiKeyHint());
    }

    @DeleteMapping("/config")
    public AjaxResult deleteConfig()
    {
        configService.delete(SecurityUtils.getUserId());
        return AjaxResult.success("AI 配置已删除");
    }

    @DeleteMapping("/config/provider/{providerCode}")
    public AjaxResult deleteProviderKey(@PathVariable String providerCode)
    {
        configService.deleteProvider(SecurityUtils.getUserId(), providerCode.toUpperCase(java.util.Locale.ROOT));
        return AjaxResult.success("所选厂商 API Key 已删除");
    }

    @PostMapping("/config/test")
    public AjaxResult testConfig()
    {
        configService.testConnection(SecurityUtils.getUserId());
        return AjaxResult.success("API Key、网络和视觉模型连通正常");
    }

    @PostMapping("/jobs")
    public AjaxResult createJob(@RequestBody PracticalAiJobRequest request)
    {
        validateRequest(request);
        accessService.assertCanViewLessonClass(request.getLessonId(), request.getEntryYear(), request.getClassCode());
        prepareClassBinding(request.getLessonId(), request.getEntryYear(), request.getClassCode());
        assertPracticalQuestion(request.getLessonId(), request.getQuestionId(),
                request.getEntryYear(), request.getClassCode());
        List<PracticalSubmissionVo> submissions = answerMapper.selectPracticalSubmissions(
                request.getLessonId(), request.getQuestionId(), request.getClassCode(),
                request.getEntryYear(), SecurityUtils.getDeptId());
        artifactService.enrichSubmissions(submissions);
        PracticalAiJob job = jobService.create(SecurityUtils.getUserId(), SecurityUtils.getDeptId(),
                request.getLessonId(), request.getQuestionId(), request.getEntryYear(),
                request.getClassCode(), request.getScopeMode(), submissions);
        return AjaxResult.success(job);
    }

    @GetMapping("/preflight")
    public AjaxResult preflight(@RequestParam Long lessonId, @RequestParam Long questionId,
                                @RequestParam String entryYear, @RequestParam String classCode)
    {
        if (StringUtils.isBlank(entryYear) || StringUtils.isBlank(classCode))
            throw new ServiceException("班级和入学年份不能为空");
        String normalizedYear = entryYear.trim();
        String normalizedClass = com.ruoyi.business.config.ClassroomRoomKey.normalizeClassCode(classCode);
        accessService.assertCanViewLessonClass(lessonId, normalizedYear, normalizedClass);
        prepareClassBinding(lessonId, normalizedYear, normalizedClass);
        assertPracticalQuestion(lessonId, questionId, normalizedYear, normalizedClass);
        List<PracticalSubmissionVo> submissions = answerMapper.selectPracticalSubmissions(
                lessonId, questionId, normalizedClass, normalizedYear, SecurityUtils.getDeptId());
        artifactService.enrichSubmissions(submissions);
        return AjaxResult.success(jobService.preflight(SecurityUtils.getUserId(), SecurityUtils.getDeptId(),
                lessonId, questionId, submissions));
    }

    @PostMapping(value = "/reference-answer", consumes = "multipart/form-data")
    public AjaxResult uploadReferenceAnswer(@RequestParam Long lessonId, @RequestParam Long questionId,
                                            @RequestParam String entryYear, @RequestParam String classCode,
                                            @RequestPart("file") MultipartFile file)
    {
        if (StringUtils.isBlank(entryYear) || StringUtils.isBlank(classCode))
            throw new ServiceException("班级和入学年份不能为空");
        String normalizedYear = entryYear.trim();
        String normalizedClass = com.ruoyi.business.config.ClassroomRoomKey.normalizeClassCode(classCode);
        accessService.assertCanViewLessonClass(lessonId, normalizedYear, normalizedClass);
        prepareClassBinding(lessonId, normalizedYear, normalizedClass);
        assertPracticalQuestion(lessonId, questionId, normalizedYear, normalizedClass);
        return AjaxResult.success("教师参考答案已保存", referenceAnswerService.upload(
                SecurityUtils.getUserId(), SecurityUtils.getDeptId(), lessonId, questionId, file));
    }

    @GetMapping("/jobs/latest")
    public AjaxResult latestJob(@RequestParam Long lessonId, @RequestParam Long questionId,
                                @RequestParam String entryYear, @RequestParam String classCode)
    {
        if (StringUtils.isBlank(entryYear) || StringUtils.isBlank(classCode))
            throw new ServiceException("班级和入学年份不能为空");
        String normalizedYear = entryYear.trim();
        String normalizedClass = com.ruoyi.business.config.ClassroomRoomKey.normalizeClassCode(classCode);
        accessService.assertCanViewLessonClass(lessonId, normalizedYear, normalizedClass);
        prepareClassBinding(lessonId, normalizedYear, normalizedClass);
        assertPracticalQuestion(lessonId, questionId, normalizedYear, normalizedClass);
        return AjaxResult.success(jobService.latest(SecurityUtils.getUserId(), lessonId, questionId,
                normalizedYear, normalizedClass));
    }

    @GetMapping("/jobs/{jobId}")
    public AjaxResult job(@PathVariable Long jobId)
    {
        return AjaxResult.success(jobService.detail(jobId, SecurityUtils.getUserId()));
    }

    @GetMapping("/jobs/{jobId}/events")
    public AjaxResult events(@PathVariable Long jobId,
                             @RequestParam(required = false, defaultValue = "0") Long afterEventId)
    {
        return AjaxResult.success(jobService.events(jobId, SecurityUtils.getUserId(), afterEventId));
    }

    @PostMapping("/jobs/{jobId}/pause") public AjaxResult pause(@PathVariable Long jobId)
    { jobService.pause(jobId, SecurityUtils.getUserId()); return AjaxResult.success("任务已暂停"); }
    @PostMapping("/jobs/{jobId}/resume") public AjaxResult resume(@PathVariable Long jobId)
    { jobService.resume(jobId, SecurityUtils.getUserId()); return AjaxResult.success("任务已继续"); }
    @PostMapping("/jobs/{jobId}/cancel") public AjaxResult cancel(@PathVariable Long jobId)
    { jobService.cancel(jobId, SecurityUtils.getUserId()); return AjaxResult.success("已请求取消任务"); }
    @PostMapping("/jobs/{jobId}/retry-failed") public AjaxResult retry(@PathVariable Long jobId)
    { jobService.retryFailed(jobId, SecurityUtils.getUserId()); return AjaxResult.success("失败作品已重新入队"); }
    @PostMapping("/jobs/{jobId}/apply") public AjaxResult apply(@PathVariable Long jobId,
                                                                @RequestBody PracticalAiApplyRequest request)
    {
        PracticalAiJob job = (PracticalAiJob) jobService.detail(jobId, SecurityUtils.getUserId()).get("job");
        accessService.assertCanViewLessonClass(job.getLessonId(), job.getEntryYear(), job.getClassCode());
        return AjaxResult.success("AI 建议批量采用完成", suggestionApplyService.apply(
                jobId, SecurityUtils.getUserId(), SecurityUtils.getDeptId(),
                request == null ? null : request.getApplyMode()));
    }

    /** 兼容旧页面，只允许补齐未评分学生。 */
    @PostMapping("/jobs/{jobId}/apply-ungraded") public AjaxResult applyUngraded(@PathVariable Long jobId)
    {
        PracticalAiJob job = (PracticalAiJob) jobService.detail(jobId, SecurityUtils.getUserId()).get("job");
        accessService.assertCanViewLessonClass(job.getLessonId(), job.getEntryYear(), job.getClassCode());
        return AjaxResult.success("AI 建议批量采用完成", suggestionApplyService.applyUngraded(
                jobId, SecurityUtils.getUserId(), SecurityUtils.getDeptId()));
    }

    private void validateRequest(PracticalAiJobRequest request)
    {
        if (request == null || request.getLessonId() == null || request.getQuestionId() == null
                || StringUtils.isBlank(request.getEntryYear()) || StringUtils.isBlank(request.getClassCode()))
            throw new ServiceException("课程、班级和操作题不能为空");
        request.setEntryYear(request.getEntryYear().trim());
        request.setClassCode(com.ruoyi.business.config.ClassroomRoomKey.normalizeClassCode(request.getClassCode()));
    }

    private void prepareClassBinding(Long lessonId, String entryYear, String classCode)
    {
        if (lessonClassQuestionBindingService != null)
        {
            lessonClassQuestionBindingService.ensureBinding(
                    lessonId, SecurityUtils.getDeptId(), entryYear, classCode);
        }
    }

    private void assertPracticalQuestion(Long lessonId, Long questionId,
                                         String entryYear, String classCode)
    {
        List<BizLessonQuestionDetailVo> questions =
                lessonClassQuestionBindingService == null
                        ? lessonQuestionMapper.selectDetailsByLessonId(lessonId)
                        : lessonClassQuestionBindingService.selectPracticalQuestions(
                                lessonId, SecurityUtils.getDeptId(), entryYear, classCode);
        for (BizLessonQuestionDetailVo question : questions)
            if (questionId.equals(question.getQuestionId()) && "practical".equals(question.getQuestionType())) return;
        throw new ServiceException("题目不属于当前课程或不是操作题");
    }
}
