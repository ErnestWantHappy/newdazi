package com.ruoyi.business.service.impl;

import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.security.PythonQuestionVisibility;
import com.ruoyi.business.domain.BizScoringItem; // P6 import
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.BizScoringItemMapper; // P6 import
import com.ruoyi.business.mapper.PracticalArtifactMapper;
import com.ruoyi.business.mapper.ProgrammingJudgeMapper;
import com.ruoyi.business.mapper.FlowchartMapper;
import com.ruoyi.business.domain.PracticalQuestionMaterial;
import com.ruoyi.business.service.AsyncConversionService;
import com.ruoyi.business.service.AnswerDeletionGuardService;
import com.ruoyi.business.service.IBizQuestionService;
import com.ruoyi.business.utils.FileConversionUtils;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.common.constant.Constants; // 导入常量类
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 题库管理Service业务层处理 (集成PDF转换与字数统计功能)
 * @author ruoyi
 */
@Service
public class BizQuestionServiceImpl implements IBizQuestionService
{
    private static final Logger log = LoggerFactory.getLogger(BizQuestionServiceImpl.class);

    /** 生产列 practical_image_max_count 为 NOT NULL DEFAULT 10；非图片模式业务上忽略，但任何更新路径都必须保留该安全默认值，不得写 NULL。 */
    private static final int PRACTICAL_IMAGE_MAX_COUNT_DEFAULT = 10;

    @Autowired
    private BizQuestionMapper bizQuestionMapper;

    @Autowired
    private BizScoringItemMapper bizScoringItemMapper; // P6 mapper

    @Autowired
    private ProgrammingJudgeMapper programmingJudgeMapper;

    @Autowired
    private AsyncConversionService asyncConversionService;

    @Autowired
    private PracticalArtifactMapper practicalArtifactMapper;

    @Autowired
    private AnswerDeletionGuardService answerDeletionGuardService;

    @Autowired
    private FlowchartMapper flowchartMapper;

    @Autowired(required = false)
    private com.ruoyi.business.service.PythonPracticeService pythonPracticeService;

    @Override
    public BizQuestion selectBizQuestionByQuestionId(Long questionId) {
        BizQuestion question = bizQuestionMapper.selectBizQuestionByQuestionId(questionId);
        if (question == null) {
            return null;
        }
        // 权限过滤：非公开题目仅创建者本人或超级管理员可查看详情
        boolean isPublic = "Y".equalsIgnoreCase(question.getIsPublic()) || "1".equals(question.getIsPublic());
        Long currentUserId = null;
        try {
            currentUserId = SecurityUtils.getUserId();
        } catch (Exception ignored) {
        }
        if (!isPublic && (currentUserId == null || !SecurityUtils.isAdmin(currentUserId))) {
            if (currentUserId == null || !currentUserId.equals(question.getCreatorId())) {
                throw new ServiceException("无权访问该私有题目");
            }
        }
        // P6: 查询评分项 (仅操作题)
        if (isFilePractical(question)) {
            question.setScoringItems(bizScoringItemMapper.selectItemsByQuestion(questionId));
            question.setPracticalMaterials(practicalArtifactMapper.selectMaterialsByQuestion(questionId));
        }
        return question;
    }

    @Override
    public List<BizQuestion> selectBizQuestionList(BizQuestion bizQuestion) {
        // 权限过滤：非管理员只能看到公共题目和自己的私有题目
        if (!SecurityUtils.isAdmin(SecurityUtils.getUserId())) {
            bizQuestion.setCreatorId(SecurityUtils.getUserId());
        }
        return bizQuestionMapper.selectBizQuestionList(bizQuestion);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertBizQuestion(BizQuestion bizQuestion)
    {
        bizQuestion.setCreateTime(DateUtils.getNowDate());
        bizQuestion.setCreatorId(SecurityUtils.getUserId());
        bizQuestion.setCreateBy(SecurityUtils.getUsername());

        processQuestionByType(bizQuestion);

        if (isPythonPractical(bizQuestion)) {
            bizQuestion.setIsPublic(PythonQuestionVisibility.normalize(bizQuestion.getIsPublic()));
        }
        int rows = bizQuestionMapper.insertBizQuestion(bizQuestion);
        
        // P6: 保存评分项
        insertScoringItems(bizQuestion);
        replacePracticalMaterials(bizQuestion);
        
        // 操作题异步转换
        triggerAsyncConversionAfterCommit(bizQuestion);
        
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateBizQuestion(BizQuestion bizQuestion)
    {
        if (!bizQuestion.isSafeMediaSave()) {
            BizQuestion stored = bizQuestionMapper.selectQuestionForUpdate(bizQuestion.getQuestionId());
            if (com.ruoyi.business.utils.QuestionMediaCodec.hasImages(bizQuestion.getMediaJson()) || (stored != null && com.ruoyi.business.utils.QuestionMediaCodec.hasImages(stored.getMediaJson())))
                throw new ServiceException("含图题目请通过题库编辑页面安全保存");
        }
        // 权限校验：非管理员只能编辑自己创建的题目
        Long currentUserId = SecurityUtils.getUserId();
        boolean isAdmin = SecurityUtils.isAdmin(currentUserId);
        
        if (!isAdmin) {
            BizQuestion existing = bizQuestionMapper.selectBizQuestionByQuestionId(bizQuestion.getQuestionId());
            if (existing != null && !currentUserId.equals(existing.getCreatorId())) {
                // 返回-1表示无权限，由Controller层处理
                return -1;
            }
        }
        
        bizQuestion.setUpdateTime(DateUtils.getNowDate());
        bizQuestion.setUpdateBy(SecurityUtils.getUsername());

        processQuestionByType(bizQuestion);

        if (isPythonPractical(bizQuestion)) {
            String visibility = bizQuestion.getIsPublic();
            // 缺省更新不能把旧私有题意外改为公开，空字段由动态 SQL 保留原值。
            bizQuestion.setIsPublic(visibility == null || visibility.trim().isEmpty()
                    ? null : PythonQuestionVisibility.normalize(visibility));
        }
        int rows = bizQuestionMapper.updateBizQuestion(bizQuestion);
        
        // P6: 更新评分项 (先删后增)
        bizScoringItemMapper.deleteBizScoringItemByQuestion(bizQuestion.getQuestionId());
        insertScoringItems(bizQuestion);
        replacePracticalMaterials(bizQuestion);
        if (isPythonPractical(bizQuestion) && pythonPracticeService != null) {
            pythonPracticeService.syncQuestionSnapshots(bizQuestion.getQuestionId());
        }
        
        // 操作题异步转换
        triggerAsyncConversionAfterCommit(bizQuestion);
        
        return rows;
    }

    /**
     * P6: 自定义辅助方法：批量保存评分项
     */
    private void insertScoringItems(BizQuestion bizQuestion) {
        if (isFilePractical(bizQuestion) && bizQuestion.getScoringItems() != null) {
            int order = 0;
            for (BizScoringItem item : bizQuestion.getScoringItems()) {
                // item_name 非空且无默认值：空名称项会被动态 SQL 跳列，落到数据库才报
                // "Field 'item_name' doesn't have a default value"，教师只看到保存失败。
                // 前置校验换成可读提示（2026-11-24 线上汉章小学教师实测触发）。
                if (item == null || StringUtils.isBlank(item.getItemName())) {
                    throw new ServiceException("评分项名称不能为空，请补全第 " + (order + 1) + " 项评分项的名称后再保存");
                }
                item.setQuestionId(bizQuestion.getQuestionId());
                item.setOrderNum(order++);
                bizScoringItemMapper.insertBizScoringItem(item);
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteBizQuestionByQuestionIds(Long[] questionIds) {
        // 权限校验：非管理员只能删除自己创建的题目
        Long currentUserId = SecurityUtils.getUserId();
        boolean isAdmin = SecurityUtils.isAdmin(currentUserId);
        
        if (!isAdmin) {
            for (Long questionId : questionIds) {
                BizQuestion question = bizQuestionMapper.selectBizQuestionByQuestionId(questionId);
                if (question != null && !currentUserId.equals(question.getCreatorId())) {
                    // 返回-1表示无权限，由Controller层处理
                    return -1;
                }
            }
        }
        for (Long id : new java.util.TreeSet<>(java.util.Arrays.asList(questionIds))) assertMediaQuestionDeletable(id);
        answerDeletionGuardService.assertQuestionsDeletable(questionIds);
        for (Long questionId : questionIds) {
            BizQuestion labQuestion = bizQuestionMapper.selectBizQuestionByQuestionId(questionId);
            if (labQuestion != null && "DATA_LAB".equals(labQuestion.getPracticalMode())) {
                assertPythonQuestionDeletable(questionId);
            }
        }
        for (Long questionId : questionIds) {
            BizQuestion question = bizQuestionMapper.selectBizQuestionByQuestionId(questionId);
            if (isPythonPractical(question) || programmingJudgeMapper.selectConfig(questionId) != null) {
                assertPythonQuestionDeletable(questionId);
            }
        }
        for (Long questionId : questionIds) {
            BizQuestion question = bizQuestionMapper.selectBizQuestionByQuestionId(questionId);
            if (isFlowchartPractical(question) || flowchartMapper.selectQuestionConfig(questionId) != null) {
                assertFlowchartQuestionDeletable(questionId);
            }
        }
        for (Long questionId : questionIds) {
            BizQuestion question = bizQuestionMapper.selectBizQuestionByQuestionId(questionId);
            if (isPythonPractical(question) || programmingJudgeMapper.selectConfig(questionId) != null) {
                deletePythonQuestionChildren(questionId);
            }
            if (isFlowchartPractical(question) || flowchartMapper.selectQuestionConfig(questionId) != null) {
                flowchartMapper.deleteQuestionConfig(questionId);
            }
        }
        return bizQuestionMapper.deleteBizQuestionByQuestionIds(questionIds);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteBizQuestionByQuestionId(Long questionId) {
        // 单删与批量删保持同一归属口径：非管理员只能删自己创建的题。
        Long currentUserId = SecurityUtils.getUserId();
        boolean isAdmin = SecurityUtils.isAdmin(currentUserId);
        if (!isAdmin) {
            BizQuestion existing = bizQuestionMapper.selectBizQuestionByQuestionId(questionId);
            if (existing != null && !currentUserId.equals(existing.getCreatorId())) {
                return -1;
            }
        }
        assertMediaQuestionDeletable(questionId);
        answerDeletionGuardService.assertQuestionsDeletable(new Long[] { questionId });
        BizQuestion question = bizQuestionMapper.selectBizQuestionByQuestionId(questionId);
        if (question != null && "DATA_LAB".equals(question.getPracticalMode())) assertPythonQuestionDeletable(questionId);
        if (isPythonPractical(question) || programmingJudgeMapper.selectConfig(questionId) != null) {
            assertPythonQuestionDeletable(questionId);
            deletePythonQuestionChildren(questionId);
        }
        if (isFlowchartPractical(question) || flowchartMapper.selectQuestionConfig(questionId) != null) {
            assertFlowchartQuestionDeletable(questionId);
            flowchartMapper.deleteQuestionConfig(questionId);
        }
        return bizQuestionMapper.deleteBizQuestionByQuestionId(questionId);
    }

    private void assertMediaQuestionDeletable(Long id) {
        BizQuestion q=bizQuestionMapper.selectQuestionForUpdate(id);
        if(q!=null && com.ruoyi.business.utils.QuestionMediaCodec.hasImages(q.getMediaJson()) && bizQuestionMapper.countMediaDependencies(id)>0)
            throw new ServiceException("含图题已被课程或历史记录使用，请保留原题；修改保存时会自动保留历史版本");
    }

    /** Python 题被课程、题单或历史记录使用时只能走专门迁移，普通删除不能制造业务孤儿。 */
    private void assertPythonQuestionDeletable(Long questionId) {
        if (programmingJudgeMapper.countQuestionDependencies(questionId) > 0) {
            throw new ServiceException("Python 题已被课程、题单、快照或提交记录使用，不能直接删除");
        }
    }

    private void deletePythonQuestionChildren(Long questionId) {
        programmingJudgeMapper.deleteTestCases(questionId);
        programmingJudgeMapper.deleteConfig(questionId);
    }

    private void assertFlowchartQuestionDeletable(Long questionId) {
        if (flowchartMapper.countQuestionDependencies(questionId) > 0) {
            throw new ServiceException("画程题已被课程、快照、草稿或提交记录使用，不能直接删除");
        }
    }

    private static final Set<String> VALID_QUESTION_TYPES = new HashSet<>(
            Arrays.asList("choice", "judgment", "practical", "typing"));

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String importQuestion(List<BizQuestion> questionList, String operName)
    {
        if (StringUtils.isNull(questionList) || questionList.isEmpty())
        {
            throw new ServiceException("导入题目数据不能为空！");
        }

        List<Map<String, Object>> errorList = new ArrayList<>();
        int rowNum = 1;

        // 阶段一：前置静态全量校验（任何一行格式不正确，整批拒绝落库）
        for (BizQuestion question : questionList)
        {
            rowNum++; // 对应 Excel 第 rowNum 行（表头占用 1 行）
            if (question == null)
            {
                addImportError(errorList, rowNum, "数据为空");
                continue;
            }

            // 题型识别与标准化
            String type = StringUtils.trimToEmpty(question.getQuestionType()).toLowerCase();
            if ("选择题".equals(type) || "单选".equals(type) || "单选题".equals(type)) {
                type = "choice";
            } else if ("判断题".equals(type) || "判断".equals(type)) {
                type = "judgment";
            } else if ("操作题".equals(type) || "操作".equals(type)) {
                type = "practical";
            } else if ("打字题".equals(type) || "打字".equals(type)) {
                type = "typing";
            }
            question.setQuestionType(type);

            if (StringUtils.isEmpty(type) || !VALID_QUESTION_TYPES.contains(type))
            {
                addImportError(errorList, rowNum, "题型无效（支持：选择题/判断题/操作题/打字题）");
                continue;
            }

            // 题干校验
            String content = question.getQuestionContent();
            if (StringUtils.isEmpty(content) || StringUtils.isEmpty(content.replaceAll("<[^>]*>", "").trim()))
            {
                addImportError(errorList, rowNum, "题干内容不能为空");
                continue;
            }

            // 具体题型参数校验与标准化
            if ("choice".equals(type))
            {
                String ans = StringUtils.trimToEmpty(question.getAnswer()).toUpperCase();
                if (StringUtils.isEmpty(ans))
                {
                    addImportError(errorList, rowNum, "选择题正确答案不能为空");
                }
                else
                {
                    question.setAnswer(ans);
                    if (!ans.matches("[A-D]"))
                    {
                        addImportError(errorList, rowNum, "选择题答案只能填写 A、B、C 或 D");
                    }
                    else if (("A".equals(ans) && StringUtils.isEmpty(question.getOptionA()))
                            || ("B".equals(ans) && StringUtils.isEmpty(question.getOptionB()))
                            || ("C".equals(ans) && StringUtils.isEmpty(question.getOptionC()))
                            || ("D".equals(ans) && StringUtils.isEmpty(question.getOptionD())))
                    {
                        addImportError(errorList, rowNum, "正确答案 " + ans + " 对应的选项内容不能为空");
                    }
                }
                if (StringUtils.isEmpty(question.getOptionA()) || StringUtils.isEmpty(question.getOptionB()))
                {
                    addImportError(errorList, rowNum, "选择题必须提供选项 A 和选项 B");
                }
            }
            else if ("judgment".equals(type))
            {
                String ans = StringUtils.trimToEmpty(question.getAnswer());
                if (StringUtils.isEmpty(ans))
                {
                    addImportError(errorList, rowNum, "判断题答案不能为空");
                }
                else if ("正确".equals(ans) || "对".equals(ans) || "1".equals(ans) || "T".equalsIgnoreCase(ans))
                {
                    question.setAnswer("T");
                }
                else if ("错误".equals(ans) || "错".equals(ans) || "0".equals(ans) || "F".equalsIgnoreCase(ans))
                {
                    question.setAnswer("F");
                }
                else
                {
                    addImportError(errorList, rowNum, "判断题答案格式不正确（请填 正确/错误 或 T/F）");
                }
            }
        }

        // 若存在任何校验错误，整批终止，返回脱敏友好的行号错误摘要
        if (!errorList.isEmpty())
        {
            // 页面用 details 表格展示全部错误；msg 保留前 200 条，避免日志和弹窗被超长文本撑爆。
            int maxShow = 200;
            StringBuilder msg = new StringBuilder();
            msg.append("题库导入前置校验未通过，共发现 ").append(errorList.size()).append(" 处格式错误，整批未导入：<br/>");
            for (int i = 0; i < Math.min(errorList.size(), maxShow); i++)
            {
                Map<String, Object> error = errorList.get(i);
                msg.append("第 ").append(error.get("row")).append(" 行：").append(error.get("reason")).append("<br/>");
            }
            if (errorList.size() > maxShow)
            {
                msg.append("... 其余 ").append(errorList.size() - maxShow).append(" 条错误已省略，请下载错误清单核对");
            }
            throw new ServiceException(msg.toString()).setData(errorList);
        }

        // 阶段二：前置校验全部通过，执行事务落库写入
        try
        {
            int successNum = 0;
            for (BizQuestion question : questionList)
            {
                if (StringUtils.isNotEmpty(operName))
                {
                    question.setCreateBy(operName);
                }
                this.insertBizQuestion(question);
                successNum++;
            }
            return "恭喜您，数据已全部导入成功！共导入 " + successNum + " 条题目。";
        }
        catch (ServiceException se)
        {
            throw se;
        }
        catch (Exception e)
        {
            // 异常脱敏：记录完整内部堆栈供运维排查，对外只返回安全中文提示，绝不泄露 SQL、堆栈或类名
            log.error("题库批量导入写库异常", e);
            throw new ServiceException("题库写入数据库失败，整批数据已自动回滚。请检查是否包含特殊不合规字符后重试。");
        }
    }

    private void addImportError(List<Map<String, Object>> errorList, int row, String reason)
    {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("row", row);
        error.put("reason", reason);
        errorList.add(error);
    }

    /**
     * 文件转换属于事务外副作用，只有题目及整批导入真正提交后才能启动。
     */
    private void triggerAsyncConversionAfterCommit(BizQuestion question)
    {
        Runnable action = () -> triggerAsyncConversionIfNeeded(question);
        if (TransactionSynchronizationManager.isActualTransactionActive())
        {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization()
            {
                @Override
                public void afterCommit() { action.run(); }
            });
        }
        else
        {
            action.run();
        }
    }

    private void processQuestionByType(BizQuestion bizQuestion) {
        String questionType = bizQuestion.getQuestionType();

        if ("typing".equals(questionType)) {
            calculateWordCount(bizQuestion);
            // 未手动设置时，按字数和年级给出推荐时长
            if ((bizQuestion.getTypingDuration() == null || bizQuestion.getTypingDuration() <= 0)
                    && bizQuestion.getWordCount() != null && bizQuestion.getWordCount() > 0) {
                int baseSpeed = (bizQuestion.getGrade() != null && bizQuestion.getGrade() <= 6) ? 20 : 40;
                int duration = (int) Math.ceil((double) bizQuestion.getWordCount() / baseSpeed);
                bizQuestion.setTypingDuration(duration);
            }
            bizQuestion.setFilePath(null);
            bizQuestion.setPreviewPath(null);
        } else if ("practical".equals(questionType)) {
            if ("DATA_LAB".equals(bizQuestion.getPracticalMode())) {
                // 实验数据和评分独立保存，不能落入下方 FILE 分支触发文件转换。
                bizQuestion.setFilePath(null);
                bizQuestion.setPreviewPath(null);
                bizQuestion.setPreviewStatus(null);
                bizQuestion.setPracticalAllowedExtensions(null);
                bizQuestion.setPracticalImageMaxCount(PRACTICAL_IMAGE_MAX_COUNT_DEFAULT);
                bizQuestion.setPracticalMaterials(null);
                bizQuestion.setScoringItems(null);
                bizQuestion.setWordCount(null);
                bizQuestion.setTypingDuration(null);
                return;
            }
            if (isPythonPractical(bizQuestion)) {
                // 在线编程由 Judge0 配置和测试点评分，不能混入文件作品和人工评分项。
                bizQuestion.setPracticalMode("PYTHON");
                bizQuestion.setFilePath(null);
                bizQuestion.setPreviewPath(null);
                bizQuestion.setPreviewStatus(null);
                bizQuestion.setPracticalAllowedExtensions(null);
                // 列 NOT NULL，非图片模式统一保留安全默认值，业务上忽略。
                bizQuestion.setPracticalImageMaxCount(PRACTICAL_IMAGE_MAX_COUNT_DEFAULT);
                bizQuestion.setPracticalMaterials(null);
                bizQuestion.setScoringItems(null);
                bizQuestion.setWordCount(null);
                bizQuestion.setTypingDuration(null);
                return;
            }
            if (isFlowchartPractical(bizQuestion)) {
                // 画程作品由结构化 JSON 和独立版本表承载，不能混入文件上传与 Office 转换链。
                bizQuestion.setPracticalMode("FLOWCHART");
                bizQuestion.setFilePath(null);
                bizQuestion.setPreviewPath(null);
                bizQuestion.setPreviewStatus(null);
                bizQuestion.setPracticalAllowedExtensions(null);
                // 列 NOT NULL，非图片模式统一保留安全默认值，业务上忽略。
                bizQuestion.setPracticalImageMaxCount(PRACTICAL_IMAGE_MAX_COUNT_DEFAULT);
                bizQuestion.setPracticalMaterials(null);
                bizQuestion.setScoringItems(null);
                bizQuestion.setWordCount(null);
                bizQuestion.setTypingDuration(null);
                return;
            }
            bizQuestion.setPracticalMode("FILE");
            if (StringUtils.isEmpty(bizQuestion.getPracticalAllowedExtensions())) {
                bizQuestion.setPracticalAllowedExtensions(
                        "doc,docx,pdf,ppt,pptx,xls,xlsx,jpg,jpeg,png");
            }
            int imageMax = bizQuestion.getPracticalImageMaxCount() == null
                    ? PRACTICAL_IMAGE_MAX_COUNT_DEFAULT : bizQuestion.getPracticalImageMaxCount();
            bizQuestion.setPracticalImageMaxCount(Math.min(Math.max(imageMax, 1), PRACTICAL_IMAGE_MAX_COUNT_DEFAULT));
            handlePracticalQuestionFile(bizQuestion);
            bizQuestion.setWordCount(null);
            bizQuestion.setTypingDuration(null);
        } else {
            bizQuestion.setWordCount(null);
            bizQuestion.setTypingDuration(null);
            bizQuestion.setFilePath(null);
            bizQuestion.setPreviewPath(null);
            bizQuestion.setPracticalAllowedExtensions(null);
            // 题型切回非操作题时同样不得把 NOT NULL 列写成 NULL，统一保留安全默认值。
            bizQuestion.setPracticalImageMaxCount(PRACTICAL_IMAGE_MAX_COUNT_DEFAULT);
            bizQuestion.setPracticalMaterials(null);
        }
    }

    /**
     * 处理操作题的文件转换 (异步模式)
     */
    private void handlePracticalQuestionFile(BizQuestion bizQuestion) {
        if (StringUtils.isEmpty(bizQuestion.getFilePath())) {
            bizQuestion.setPreviewPath(null);
            bizQuestion.setPreviewStatus(null);
            return;
        }

        String urlPath = bizQuestion.getFilePath();
        String lower = urlPath.toLowerCase();
        if (lower.endsWith(".pdf") || lower.endsWith(".jpg")
                || lower.endsWith(".jpeg") || lower.endsWith(".png")) {
            bizQuestion.setPreviewStatus("success");
            bizQuestion.setPreviewPath(urlPath);
        } else if (lower.endsWith(".zip") || lower.endsWith(".rar") || lower.endsWith(".7z")) {
            // 压缩包没有可渲染的视觉内容；交给 LibreOffice 只会失败并让状态卡在 pending。
            // 与批量补丁同一语义：标记 unsupported，教师端按“仅下载”展示。
            bizQuestion.setPreviewStatus("unsupported");
            bizQuestion.setPreviewPath(null);
        } else {
            // Office 起始文件统一生成 PDF；不再把 Word 后缀规则误用于 PPT/Excel。
            bizQuestion.setPreviewStatus("pending");
            String fileSystemRelativePath = urlPath.replaceFirst(Constants.RESOURCE_PREFIX, "");
            String pdfRelativePath = fileSystemRelativePath.replaceAll("(?i)\\.[^.\\/]+$", ".pdf");
            bizQuestion.setPreviewPath(Constants.RESOURCE_PREFIX + pdfRelativePath);
        }
    }

    private void calculateWordCount(BizQuestion bizQuestion) {
        if (StringUtils.isNotEmpty(bizQuestion.getQuestionContent())) {
            String plainText = bizQuestion.getQuestionContent().replaceAll("<[^>]*>", "");
            String denseText = plainText.replaceAll("\\s+", "");
            bizQuestion.setWordCount(denseText.length());
        } else {
            bizQuestion.setWordCount(0);
        }
    }

    /**
     * 触发操作题异步转换（如果需要）
     */
    private void triggerAsyncConversionIfNeeded(BizQuestion bizQuestion) {
        if (isFilePractical(bizQuestion)
            && "pending".equals(bizQuestion.getPreviewStatus())
            && bizQuestion.getQuestionId() != null) {
            
            String urlPath = bizQuestion.getFilePath();
            String fileSystemRelativePath = urlPath.replaceFirst(Constants.RESOURCE_PREFIX, "");
            String originalFullPath = RuoYiConfig.getProfile() + fileSystemRelativePath;
            String outputDir = new java.io.File(originalFullPath).getParent();
            
            asyncConversionService.convertQuestionAsync(
                bizQuestion.getQuestionId(), 
                originalFullPath, 
                outputDir, 
                bizQuestion.getPreviewPath()
            );
            log.info("【题库】已触发异步转换 questionId={}", bizQuestion.getQuestionId());
        }
    }

    /**
     * 题目素材采用独立清单；起始文件可见、补充资源可见、参考答案仅教师可见。
     */
    private void replacePracticalMaterials(BizQuestion question)
    {
        if (question.getQuestionId() == null) return;
        practicalArtifactMapper.deleteMaterialsByQuestion(question.getQuestionId());
        if (!isFilePractical(question)) return;

        int order = 0;
        if (StringUtils.isNotEmpty(question.getFilePath()))
        {
            PracticalQuestionMaterial starter = buildMaterial(
                    question.getQuestionId(), "STARTER", order++, question.getFilePath());
            practicalArtifactMapper.insertQuestionMaterial(starter);
        }
        if (question.getPracticalMaterials() == null) return;
        for (PracticalQuestionMaterial source : question.getPracticalMaterials())
        {
            if (source == null || StringUtils.isEmpty(source.getResourcePath())
                    || "STARTER".equalsIgnoreCase(source.getMaterialType())) continue;
            String type = "REFERENCE".equalsIgnoreCase(source.getMaterialType())
                    ? "REFERENCE" : "RESOURCE";
            String extension = extensionOf(source.getResourcePath());
            if ("zip".equals(extension) && "STARTER".equals(type))
            {
                throw new ServiceException("压缩包只能作为教师资源或参考材料");
            }
            PracticalQuestionMaterial material = buildMaterial(
                    question.getQuestionId(), type, order++, source.getResourcePath());
            material.setOriginalFileName(StringUtils.isNotEmpty(source.getOriginalFileName())
                    ? source.getOriginalFileName() : material.getOriginalFileName());
            practicalArtifactMapper.insertQuestionMaterial(material);
        }
    }

    private PracticalQuestionMaterial buildMaterial(Long questionId, String type, int order, String path)
    {
        PracticalQuestionMaterial material = new PracticalQuestionMaterial();
        material.setQuestionId(questionId);
        material.setMaterialType(type);
        material.setFileOrder(order);
        material.setResourcePath(path);
        material.setOriginalFileName(path.substring(path.lastIndexOf('/') + 1));
        material.setFileExtension(extensionOf(path));
        // 起始文件大小必须落库，否则协作候选列表只能显示 0B
        material.setFileSize(physicalFileSize(path));
        material.setCreateBy(SecurityUtils.getUsername());
        material.setCreateTime(DateUtils.getNowDate());
        return material;
    }

    /**
     * 按 profile 资源路径读取物理文件大小；文件缺失时返回 null，由调用方兜底。
     */
    private Long physicalFileSize(String path)
    {
        try
        {
            if (StringUtils.isEmpty(path)) return null;
            String relative = path.replaceFirst(Constants.RESOURCE_PREFIX, "");
            java.io.File file = new java.io.File(RuoYiConfig.getProfile() + relative);
            return file.isFile() ? file.length() : null;
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private String extensionOf(String path)
    {
        int dot = path == null ? -1 : path.lastIndexOf('.');
        return dot < 0 ? "" : path.substring(dot + 1).toLowerCase();
    }

    private boolean isPythonPractical(BizQuestion question)
    {
        return question != null && "practical".equals(question.getQuestionType())
                && "PYTHON".equalsIgnoreCase(question.getPracticalMode());
    }

    private boolean isFilePractical(BizQuestion question)
    {
        return question != null && "practical".equals(question.getQuestionType())
                && (question.getPracticalMode() == null
                    || "FILE".equalsIgnoreCase(question.getPracticalMode()));
    }

    private boolean isFlowchartPractical(BizQuestion question)
    {
        return question != null && "practical".equals(question.getQuestionType())
                && "FLOWCHART".equalsIgnoreCase(question.getPracticalMode());
    }
}
