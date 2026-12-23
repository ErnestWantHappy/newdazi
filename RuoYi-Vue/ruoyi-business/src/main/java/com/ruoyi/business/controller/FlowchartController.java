package com.ruoyi.business.controller;

import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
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
import com.ruoyi.business.domain.FlowchartQuestionConfig;
import com.ruoyi.business.service.FlowchartAiAnswerService;
import com.ruoyi.business.service.FlowchartService;
import com.ruoyi.business.service.ClassroomTaskStateService;
import com.ruoyi.business.service.ClassroomGuardService;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.domain.BizStudent;
import org.springframework.beans.factory.annotation.Autowired;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;

/** 画程流程图操作题接口。 */
@RestController
@RequestMapping("/business/flowchart")
public class FlowchartController extends BaseController {
    private final FlowchartService service;

    @Autowired private ClassroomTaskStateService taskStateService;
    @Autowired private BizStudentMapper studentMapper;
    @Autowired private FlowchartAiAnswerService flowchartAiAnswerService;
    @Autowired private ClassroomGuardService classroomGuardService;

    public FlowchartController(FlowchartService service) { this.service = service; }

    @PreAuthorize("@ss.hasPermi('business:question:query') or @ss.hasPermi('business:question:edit')")
    @GetMapping("/question/{questionId}")
    public AjaxResult question(@PathVariable Long questionId) {
        Long userId = SecurityUtils.getUserId();
        return success(service.teacherConfig(questionId, userId, SecurityUtils.isAdmin(userId)));
    }

    /**
     * 教师侧课程选题可只读预览公开或本人题的基础图和参考答案，不返回编辑配置。
     */
    @PreAuthorize("@ss.hasPermi('business:question:query') or @ss.hasPermi('business:question:edit')")
    @GetMapping("/question/{questionId}/preview")
    public AjaxResult questionPreview(@PathVariable Long questionId) {
        Long userId = SecurityUtils.getUserId();
        return success(service.teacherPreview(questionId, userId, SecurityUtils.isAdmin(userId)));
    }

    @PreAuthorize("@ss.hasPermi('business:question:edit') or @ss.hasPermi('business:question:add')")
    @PutMapping("/question/{questionId}")
    public AjaxResult saveQuestion(@PathVariable Long questionId,
                                   @RequestBody FlowchartQuestionConfig request) {
        Long userId = SecurityUtils.getUserId();
        return success(service.saveTeacherConfig(questionId, request, userId,
                SecurityUtils.isAdmin(userId), SecurityUtils.getUsername()));
    }

    @PreAuthorize("@ss.hasPermi('business:question:edit') or @ss.hasPermi('business:question:add')")
    @PostMapping("/question/generate-rules")
    public AjaxResult generateRules(@RequestBody Map<String, Object> request) {
        Object answerJson = request == null ? null : request.get("answerJson");
        if (answerJson == null) throw new ServiceException("标准答案不能为空");
        // BaseController 同时存在 success(String message)，显式按数据返回，避免规则 JSON 被误放进 msg。
        return success((Object) service.generateRules(String.valueOf(answerJson)));
    }

    /**
     * 拍照 + AI 生成流程图标准答案草稿：只返回规范化后的 answerJson，不写库，由老师核对后走现有保存接口落库。
     */
    @PreAuthorize("@ss.hasPermi('business:question:edit') or @ss.hasPermi('business:question:add')")
    @PostMapping(value = "/question/ai-generate-answer", consumes = "multipart/form-data")
    public AjaxResult aiGenerateAnswer(@RequestPart("file") MultipartFile file,
                                       @RequestParam(required = false) String title,
                                       @RequestParam(required = false) String gradeText,
                                       @RequestParam(required = false) String semesterText,
                                       @RequestParam(required = false) Integer lessonNum) {
        return success(flowchartAiAnswerService.generate(file, title, gradeText, semesterText,
                lessonNum, SecurityUtils.getUserId()));
    }

    @PreAuthorize("@studentSs.isStudent()")
    @GetMapping("/student/workspace")
    public AjaxResult workspace(@RequestParam Long lessonId, @RequestParam Long questionId) {
        classroomGuardService.assertAllowed(currentStudent(), lessonId, "READ", "画程作品");
        return success(service.studentWorkspace(SecurityUtils.getUserId(), SecurityUtils.getDeptId(),
                lessonId, questionId));
    }

    @PreAuthorize("@studentSs.isStudent()")
    @PutMapping("/student/draft")
    public AjaxResult draft(@RequestBody Map<String, Object> request) {
        Long lessonId = requiredLong(request, "lessonId");
        Long questionId = requiredLong(request, "questionId");
        classroomGuardService.assertAllowed(currentStudent(), lessonId, "UPLOAD", "画程草稿");
        Object result = service.saveDraft(SecurityUtils.getUserId(), SecurityUtils.getDeptId(),
                lessonId, questionId, requiredInt(request, "expectedRevision"), requiredString(request, "documentJson"));
        BizStudent student = currentStudent();
        // 退回任务在再次提交前保留 RETURNED，避免当前课程的草稿保存后失去重交状态。
        if (!taskStateService.isReturned(student.getStudentId(), lessonId, questionId)) {
            taskStateService.markSafely(student, student.getDeptId(), lessonId, questionId,
                    ClassroomTaskStateService.WORKING);
        }
        return success(result);
    }

    @PreAuthorize("@studentSs.isStudent()")
    @PostMapping("/student/submit")
    public AjaxResult submit(@RequestBody Map<String, Object> request) {
        Long lessonId = requiredLong(request, "lessonId");
        Long questionId = requiredLong(request, "questionId");
        classroomGuardService.assertAllowed(currentStudent(), lessonId, "SUBMIT", "画程提交");
        Object result = service.submit(SecurityUtils.getUserId(), SecurityUtils.getDeptId(),
                lessonId, questionId, requiredInt(request, "expectedRevision"));
        return success(result);
    }

    @PreAuthorize("@studentSs.isStudent()")
    @PostMapping("/student/reopen")
    public AjaxResult reopen(@RequestBody Map<String, Object> request) {
        Long lessonId = requiredLong(request, "lessonId");
        Long questionId = requiredLong(request, "questionId");
        classroomGuardService.assertAllowed(currentStudent(), lessonId, "UPLOAD", "画程重新作答");
        return success(service.reopen(SecurityUtils.getUserId(), SecurityUtils.getDeptId(),
                lessonId, questionId));
    }

    @PreAuthorize("@ss.hasRole('teacher') or @ss.hasRole('admin')")
    @GetMapping("/grading/submission")
    public AjaxResult grading(@RequestParam Long lessonId, @RequestParam Long questionId,
                              @RequestParam Long studentId,
                              @RequestParam(required = false) Integer versionNo) {
        return success(service.gradingSubmission(lessonId, questionId, studentId, versionNo));
    }

    private Long requiredLong(Map<String, Object> request, String key) {
        Object value = request == null ? null : request.get(key);
        if (value == null) throw new ServiceException(key + " 不能为空");
        if (value instanceof Number) return ((Number) value).longValue();
        try { return Long.valueOf(String.valueOf(value)); }
        catch (NumberFormatException e) { throw new ServiceException(key + " 参数不正确"); }
    }

    private BizStudent currentStudent() {
        BizStudent student = studentMapper.selectBizStudentByUserId(SecurityUtils.getUserId());
        if (student == null) throw new ServiceException("未找到学生信息");
        return student;
    }

    private Integer requiredInt(Map<String, Object> request, String key) {
        Object value = request == null ? null : request.get(key);
        if (value == null) throw new ServiceException(key + " 不能为空");
        if (value instanceof Number) return ((Number) value).intValue();
        try { return Integer.valueOf(String.valueOf(value)); }
        catch (NumberFormatException e) { throw new ServiceException(key + " 参数不正确"); }
    }

    private String requiredString(Map<String, Object> request, String key) {
        Object value = request == null ? null : request.get(key);
        if (value == null) throw new ServiceException(key + " 不能为空");
        return String.valueOf(value);
    }
}
