package com.ruoyi.business.service;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.business.constant.ResearchActivityConstants;
import com.ruoyi.business.domain.BizLesson;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.domain.BizStudentAnswer;
import com.ruoyi.business.domain.BizTeacherClass;
import com.ruoyi.business.domain.CountyExamAnswer;
import com.ruoyi.business.mapper.BizLessonMapper;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.BizStudentAnswerMapper;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.mapper.BizTeacherClassMapper;
import com.ruoyi.business.mapper.CountyExamAnswerMapper;
import com.ruoyi.business.mapper.ResourceAccessMapper;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;

/**
 * 本地文件读取授权服务。
 */
@Service
public class ResourceAccessService
{
    private static final Pattern NORMALIZED_ATTACHMENT_ID_PATTERN =
            Pattern.compile("-attachment-([1-9]\\d{0,17})-", Pattern.CASE_INSENSITIVE);

    @Autowired private DataLabAccessService dataLabAccessService;
    @Autowired
    private ResourceAccessMapper resourceAccessMapper;

    @Autowired
    private BizStudentAnswerMapper studentAnswerMapper;

    @Autowired
    private CountyExamAnswerMapper countyAnswerMapper;

    @Autowired
    private BizQuestionMapper questionMapper;

    @Autowired
    private BizStudentMapper studentMapper;

    @Autowired
    private BizTeacherClassMapper teacherClassMapper;

    @Autowired
    private BizLessonMapper lessonMapper;

    @Autowired
    private ClassroomGuardService classroomGuardService;

    /**
     * 校验当前登录用户能否读取资源，并返回统一的数据库资源路径。
     */
    public String assertCanRead(String rawResource)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (loginUser == null)
        {
            throw new ServiceException("请先登录");
        }
        String resource = normalizeResource(rawResource);
        String lowerResource = resource.toLowerCase(Locale.ROOT);
        // 头像在安全配置中本就允许匿名读取，通用预览只需登录，不能因无业务归属而 403。
        if (lowerResource.startsWith("/profile/avatar/"))
        {
            return resource;
        }
        // 教研图片没有独立归属表；可读角色必须与教研活动模块保持一致（管理员/教师/教研员）。
        if (lowerResource.startsWith("/profile/upload/research-activity/images/")
                && (isAdmin(loginUser)
                    || hasRole(loginUser, ResearchActivityConstants.ROLE_ADMIN)
                    || hasRole(loginUser, ResearchActivityConstants.ROLE_TEACHER)
                    || hasRole(loginUser, ResearchActivityConstants.ROLE_RESEARCHER)))
        {
            return resource;
        }
        // 实验图表必须按提交归属鉴权，不能落入教师通用文件的放行分支。
        if (resource.toLowerCase(Locale.ROOT).startsWith("/profile/datalab/"))
        {
            dataLabAccessService.chart(resource);
            return resource;
        }
        if (resource.toLowerCase(Locale.ROOT).startsWith("/profile/upload/student-answer-artifact/paper-pending/"))
        {
            throw new ServiceException("纸质导入暂存文件不可通过通用资源接口读取");
        }
        if (resource.toLowerCase(Locale.ROOT).startsWith("/profile/upload/guide-sheet/"))
        {
            throw new ServiceException("导学单作品只能通过专用接口读取");
        }

        Long answerId = resolveIndexedStudentAnswerId(resource);
        if (answerId != null && answerId > 0)
        {
            assertStudentAnswerAccess(studentAnswerMapper.selectById(answerId), loginUser, resource);
            return resource;
        }

        Long countyAnswerId = resourceAccessMapper.selectCountyAnswerIdByResource(resource);
        if (countyAnswerId != null && countyAnswerId > 0)
        {
            assertCountyAnswerAccess(countyAnswerMapper.selectById(countyAnswerId), loginUser);
            return resource;
        }

        Long questionId = resourceAccessMapper.selectQuestionIdByResource(resource);
        if (questionId != null && questionId > 0)
        {
            assertQuestionAccess(questionMapper.selectBizQuestionByQuestionId(questionId), loginUser, resource);
            return resource;
        }

        Long referenceQuestionId = resourceAccessMapper.selectReferenceQuestionIdByResource(resource);
        if (referenceQuestionId != null && referenceQuestionId > 0)
        {
            BizQuestion question = questionMapper.selectBizQuestionByQuestionId(referenceQuestionId);
            if (question != null && (isAdmin(loginUser)
                    || ((hasRole(loginUser, "teacher") || hasRole(loginUser, "researcher"))
                        && ("Y".equalsIgnoreCase(question.getIsPublic())
                            || loginUser.getUserId().equals(question.getCreatorId())))))
            {
                return resource;
            }
            throw new ServiceException("无权访问该教师参考答案");
        }

        if (resourceAccessMapper.countCountyQuestionResource(resource) > 0)
        {
            assertCountyQuestionAccess(resource, loginUser);
            return resource;
        }

        Map<String, Object> exemptionOwner =
                resourceAccessMapper.selectExemptionAttachmentOwner(resource);
        if (exemptionOwner != null)
        {
            assertExemptionAttachmentAccess(exemptionOwner, loginUser);
            return resource;
        }

        // 仅当以上快速索引分支全部未命中且路径为页图格式时，才查询页图 JSON 字段；
        // 若路径含 -attachment-<id>- 标记则优先按主键精准校验，未命中再兜底全表扫描。
        if (isNormalizedPageImageResource(lowerResource))
        {
            Long jsonAnswerId = resolveStudentAnswerIdByResourceJson(resource);
            if (jsonAnswerId != null && jsonAnswerId > 0)
            {
                assertStudentAnswerAccess(studentAnswerMapper.selectById(jsonAnswerId), loginUser, resource);
                return resource;
            }
        }

        // 通用上传没有独立归属表：先按路径反查题目归属，创建者和同校管理员可读；
        // 仍查不到归属（如旧草稿无任何业务记录）时，只有管理员放行，学生和其他教师一律拒绝。
        Map<String, Object> questionOwner = resourceAccessMapper.selectQuestionOwnerByResource(resource);
        if (questionOwner != null)
        {
            Long creatorId = numberAsLong(questionOwner.get("creatorId"));
            if (loginUser.getUserId().equals(creatorId))
            {
                return resource;
            }
            assertQuestionAccess(questionMapper.selectBizQuestionByQuestionId(
                    numberAsLong(questionOwner.get("questionId"))), loginUser);
            return resource;
        }
        if (isAdmin(loginUser))
        {
            return resource;
        }
        throw new ServiceException("无权访问该文件");
    }

    /**
     * 四条索引查询分别取最大 answer_id，保持原 UNION ALL 的“取最新归属”语义；
     * JSON 页图扫描延后到题目/抽测/豁免等快速索引分支之后再兜底。
     */
    private Long resolveIndexedStudentAnswerId(String resource)
    {
        Long answerId = resourceAccessMapper.selectAnswerIdByAnswerText(resource);
        answerId = maxAnswerId(answerId, resourceAccessMapper.selectAnswerIdByPreviewPath(resource));
        answerId = maxAnswerId(answerId, resourceAccessMapper.selectAttachmentAnswerIdByResourcePath(resource));
        answerId = maxAnswerId(answerId, resourceAccessMapper.selectAttachmentAnswerIdByPreviewPath(resource));
        return answerId;
    }

    private Long resolveStudentAnswerIdByResourceJson(String resource)
    {
        Long attachmentId = extractNormalizedAttachmentId(resource);
        if (attachmentId != null)
        {
            Long fastAnswerId = resourceAccessMapper.selectStudentAnswerIdByAttachmentAndResourceJson(
                    attachmentId, resource);
            if (fastAnswerId != null && fastAnswerId > 0)
            {
                return fastAnswerId;
            }
        }
        return resourceAccessMapper.selectStudentAnswerIdByResourceJson(resource);
    }

    private Long extractNormalizedAttachmentId(String resource)
    {
        if (StringUtils.isEmpty(resource))
        {
            return null;
        }
        Matcher matcher = NORMALIZED_ATTACHMENT_ID_PATTERN.matcher(resource);
        String matched = null;
        // 取路径最后一次匹配，避免父目录或原文件名偶发包含相同片段。
        while (matcher.find())
        {
            matched = matcher.group(1);
        }
        if (matched == null)
        {
            return null;
        }
        try
        {
            long id = Long.parseLong(matched);
            return id > 0 ? id : null;
        }
        catch (NumberFormatException e)
        {
            return null;
        }
    }

    private boolean isNormalizedPageImageResource(String lowerResource)
    {
        return lowerResource.endsWith(".png")
                || lowerResource.endsWith(".jpg")
                || lowerResource.endsWith(".jpeg")
                || lowerResource.endsWith(".webp");
    }

    private Long maxAnswerId(Long left, Long right)
    {
        if (left == null || left <= 0L)
        {
            return right;
        }
        if (right == null || right <= 0L)
        {
            return left;
        }
        return Math.max(left, right);
    }

    private void assertExemptionAttachmentAccess(Map<String, Object> owner, LoginUser loginUser)
    {
        if (isAdmin(loginUser) || hasRole(loginUser, "researcher"))
        {
            return;
        }
        Long teacherId = numberAsLong(owner.get("teacherId"));
        Long deptId = numberAsLong(owner.get("deptId"));
        if (hasRole(loginUser, "teacher")
                && loginUser.getUserId().equals(teacherId)
                && sameDept(loginUser.getDeptId(), deptId))
        {
            return;
        }
        throw new ServiceException("无权访问该免抽测申请附件");
    }

    private void assertStudentAnswerAccess(BizStudentAnswer answer, LoginUser loginUser, String resource)
    {
        if (answer == null)
        {
            throw new ServiceException("文件记录不存在");
        }
        BizStudent owner = studentMapper.selectBizStudentByStudentId(answer.getStudentId());
        BizStudent currentStudent = studentMapper.selectBizStudentByUserId(loginUser.getUserId());
        if (currentStudent != null && currentStudent.getStudentId().equals(answer.getStudentId()))
        {
            classroomGuardService.assertAllowed(currentStudent, answer.getLessonId(), "READ", resource);
            return;
        }
        if (isAdmin(loginUser))
        {
            return;
        }
        // 教研员监管接口已做只读权限校验，资源层允许其跨校预览学生作品。
        if (hasRole(loginUser, "researcher"))
        {
            return;
        }
        BizLesson lesson = lessonMapper.selectBizLessonByLessonId(answer.getLessonId());
        if (owner == null || lesson == null || !sameDept(loginUser.getDeptId(), owner.getDeptId())
                || !sameDept(loginUser.getDeptId(), lesson.getDeptId()))
        {
            throw new ServiceException("无权访问该学生作品");
        }
        BizTeacherClass teacherClass = new BizTeacherClass();
        teacherClass.setUserId(loginUser.getUserId());
        teacherClass.setDeptId(loginUser.getDeptId());
        teacherClass.setEntryYear(owner.getEntryYear());
        teacherClass.setClassCode(owner.getClassCode());
        if (teacherClassMapper.checkTeacherClassExists(teacherClass) <= 0)
        {
            throw new ServiceException("无权访问该学生作品");
        }
    }

    private void assertCountyAnswerAccess(CountyExamAnswer answer, LoginUser loginUser)
    {
        if (answer == null)
        {
            throw new ServiceException("文件记录不存在");
        }
        BizStudent currentStudent = studentMapper.selectBizStudentByUserId(loginUser.getUserId());
        if (currentStudent != null && currentStudent.getStudentId().equals(answer.getStudentId()))
        {
            return;
        }
        if (isAdmin(loginUser))
        {
            return;
        }
        if (loginUser.getUserId().equals(answer.getGraderId())
                && resourceAccessMapper.countCountyAnswerForActiveGrader(
                        answer.getAnswerId(), loginUser.getUserId()) > 0)
        {
            return;
        }
        throw new ServiceException("无权访问该区域抽测作品");
    }

    private void assertQuestionAccess(BizQuestion question, LoginUser loginUser)
    {
        assertQuestionAccess(question, loginUser, null);
    }

    private void assertQuestionAccess(BizQuestion question, LoginUser loginUser, String resource)
    {
        if (question == null)
        {
            throw new ServiceException("题目资源不存在");
        }
        if (isAdmin(loginUser) || "Y".equalsIgnoreCase(question.getIsPublic())
                || loginUser.getUserId().equals(question.getCreatorId()))
        {
            return;
        }
        BizStudent currentStudent = studentMapper.selectBizStudentByUserId(loginUser.getUserId());
        if (currentStudent != null
                && resourceAccessMapper.countCurrentLessonQuestionForStudent(
                        currentStudent.getStudentId(), question.getQuestionId()) > 0)
        {
            return;
        }
        if (resource != null && currentStudent != null && resourceAccessMapper.countCountyQuestionResourceForStudent(
                resource, currentStudent.getStudentId()) > 0)
        {
            return;
        }
        throw new ServiceException("无权访问该题目资源");
    }

    private void assertCountyQuestionAccess(String resource, LoginUser loginUser)
    {
        if (isAdmin(loginUser) || hasRole(loginUser, "researcher"))
        {
            return;
        }
        BizStudent currentStudent = studentMapper.selectBizStudentByUserId(loginUser.getUserId());
        if (currentStudent != null
                && resourceAccessMapper.countCountyQuestionResourceForStudent(
                        resource, currentStudent.getStudentId()) > 0)
        {
            return;
        }
        if (resourceAccessMapper.countCountyQuestionResourceForGrader(resource, loginUser.getUserId()) > 0)
        {
            return;
        }
        throw new ServiceException("无权访问该区域抽测题目资源");
    }

    private String normalizeResource(String rawResource)
    {
        if (StringUtils.isEmpty(rawResource))
        {
            throw new ServiceException("资源路径不能为空");
        }
        String value = rawResource;
        for (int i = 0; i < 2; i++)
        {
            try
            {
                String decoded = URLDecoder.decode(value, StandardCharsets.UTF_8.name());
                if (decoded.equals(value))
                {
                    break;
                }
                value = decoded;
            }
            catch (Exception e)
            {
                throw new ServiceException("资源路径格式错误");
            }
        }
        value = value.replace('\\', '/');
        int profileIndex = value.toLowerCase(Locale.ROOT).indexOf("/profile/");
        if (profileIndex < 0)
        {
            throw new ServiceException("资源路径非法");
        }
        String normalized = value.substring(profileIndex).replaceAll("/{2,}", "/");
        if (normalized.contains("../") || normalized.endsWith("/.."))
        {
            throw new ServiceException("资源路径非法");
        }
        return normalized;
    }

    private boolean isAdmin(LoginUser loginUser)
    {
        return loginUser.getUser() != null && loginUser.getUser().isAdmin();
    }

    private boolean hasRole(LoginUser loginUser, String roleKey)
    {
        return loginUser.getUser() != null
                && loginUser.getUser().getRoles() != null
                && loginUser.getUser().getRoles().stream()
                        .anyMatch(role -> roleKey.equals(role.getRoleKey()));
    }

    private boolean sameDept(Long left, Long right)
    {
        return left != null && left.equals(right);
    }

    private Long numberAsLong(Object value)
    {
        if (value instanceof Number)
        {
            return ((Number) value).longValue();
        }
        return value == null ? null : Long.valueOf(String.valueOf(value));
    }
}
