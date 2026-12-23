package com.ruoyi.business.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.BizQuestionContext;
import com.ruoyi.business.domain.QuestionMedia;
import com.ruoyi.business.mapper.BizQuestionContextMapper;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.utils.QuestionMediaCodec;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;

/**
 * 题库共用情境管理服务
 */
@Service
public class QuestionContextService
{
    @Autowired private BizQuestionContextMapper contextMapper;
    @Autowired private BizQuestionMapper questionMapper;
    @Autowired private QuestionImageService images;
    @Autowired private QuestionSaveService saveService;

    public BizQuestionContext getDetail(Long contextId)
    {
        BizQuestionContext ctx = contextMapper.selectById(contextId);
        if (ctx == null) throw new ServiceException("情境材料不存在");
        Long userId = SecurityUtils.getUserId();
        boolean admin = SecurityUtils.isAdmin(userId);
        List<BizQuestion> questions = contextMapper.selectQuestionsByContextId(contextId);
        boolean hasPublic = questions.stream().anyMatch(q -> "Y".equalsIgnoreCase(q.getIsPublic()) || "1".equals(q.getIsPublic()));
        if (!admin && !userId.equals(ctx.getCreatorId()) && !hasPublic) {
            throw new ServiceException("无权查看该情境材料", 403);
        }
        ctx.setQuestions(questions);
        return ctx;
    }

    @Transactional(rollbackFor = Exception.class)
    public BizQuestionContext updateContext(Long contextId, BizQuestionContext request)
    {
        BizQuestionContext existing = contextMapper.selectForUpdate(contextId);
        if (existing == null) throw new ServiceException("情境材料不存在");
        Long userId = SecurityUtils.getUserId();
        if (!SecurityUtils.isAdmin(userId) && !userId.equals(existing.getCreatorId())) {
            throw new ServiceException("无权编辑他人创建的情境材料", 403);
        }
        validateContextBody(request);
        List<BizQuestion> linked = contextMapper.selectQuestionsByContextId(contextId);
        for (BizQuestion q : linked) {
            if (saveService.used(q.getQuestionId())) {
                throw new ServiceException("该情境下已有题目被课程或区域抽测使用，为保护历史成绩，不能直接修改原情境；请在题库中复制或新建情境");
            }
        }
        existing.setTitle(trimToNull(request.getTitle(), 200));
        existing.setContent(request.getContent() == null ? "" : request.getContent().trim());
        existing.setMedia(QuestionMediaCodec.normalize(request.getMedia()));
        existing.setUpdateBy(SecurityUtils.getUsername());
        images.bindContext(existing, contextMapper.selectById(contextId));
        contextMapper.updateContext(existing);
        return getDetail(contextId);
    }

    @Transactional(rollbackFor = Exception.class)
    public BizQuestionContext bindQuestions(BindRequest request)
    {
        if (request == null || request.questionIds == null || request.questionIds.isEmpty()) {
            throw new ServiceException("请至少选择一道选择题进行情境绑定");
        }
        List<Long> orderedIds = new ArrayList<>(new LinkedHashSet<>(request.questionIds));
        Long userId = SecurityUtils.getUserId();
        boolean admin = SecurityUtils.isAdmin(userId);
        for (Long qid : orderedIds) {
            BizQuestion q = questionMapper.selectQuestionForUpdate(qid);
            if (q == null) throw new ServiceException("存在已删除的题目，请刷新后重试");
            if (!"choice".equals(q.getQuestionType())) throw new ServiceException("仅支持为选择题绑定共用情境");
            if (!admin && !userId.equals(q.getCreatorId())) throw new ServiceException("只能绑定自己创建的题目", 403);
        }

        BizQuestionContext target;
        Set<Long> oldContextIds = new LinkedHashSet<>();
        for (Long qid : orderedIds) {
            BizQuestion q = questionMapper.selectQuestionForUpdate(qid);
            if (q.getContextId() != null) oldContextIds.add(q.getContextId());
        }

        if (request.contextId != null) {
            target = contextMapper.selectForUpdate(request.contextId);
            if (target == null) throw new ServiceException("目标情境不存在");
            if (!admin && !userId.equals(target.getCreatorId())) throw new ServiceException("无权绑定到他人创建的情境", 403);
            if (request.content != null || request.media != null || request.title != null) {
                if (request.title != null) target.setTitle(trimToNull(request.title, 200));
                if (request.content != null) target.setContent(request.content.trim());
                if (request.media != null) target.setMedia(QuestionMediaCodec.normalize(request.media));
                validateContextBody(target);
                images.bindContext(target, contextMapper.selectById(target.getContextId()));
                target.setUpdateBy(SecurityUtils.getUsername());
                contextMapper.updateContext(target);
            }
        } else {
            target = new BizQuestionContext();
            target.setTitle(trimToNull(request.title, 200));
            target.setContent(request.content == null ? "" : request.content.trim());
            target.setMedia(QuestionMediaCodec.normalize(request.media));
            validateContextBody(target);
            target.setCreatorId(userId);
            target.setCreateBy(SecurityUtils.getUsername());
            images.bindContext(target, null);
            contextMapper.insertContext(target);
        }

        int baseOrder = 0;
        if (request.contextId != null) {
            List<BizQuestion> existing = contextMapper.selectQuestionsByContextId(target.getContextId());
            for (BizQuestion eq : existing) {
                if (!orderedIds.contains(eq.getQuestionId()) && eq.getContextOrder() != null) {
                    baseOrder = Math.max(baseOrder, eq.getContextOrder());
                }
            }
        }
        int order = baseOrder + 1;
        for (Long qid : orderedIds) {
            contextMapper.updateQuestionContext(qid, target.getContextId(), order++);
        }
        for (Long oldId : oldContextIds) {
            if (!oldId.equals(target.getContextId()) && contextMapper.countQuestionsByContextId(oldId) == 0) {
                contextMapper.deleteById(oldId);
            }
        }
        return getDetail(target.getContextId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void unbindQuestions(List<Long> questionIds)
    {
        if (questionIds == null || questionIds.isEmpty()) {
            throw new ServiceException("请选择要解除情境绑定的题目");
        }
        Long userId = SecurityUtils.getUserId();
        boolean admin = SecurityUtils.isAdmin(userId);
        Set<Long> affectedContexts = new LinkedHashSet<>();
        for (Long qid : questionIds) {
            BizQuestion q = questionMapper.selectQuestionForUpdate(qid);
            if (q == null) continue;
            if (!admin && !userId.equals(q.getCreatorId())) {
                throw new ServiceException("只能操作自己创建的题目", 403);
            }
            if (saveService.used(qid)) {
                throw new ServiceException("该题目已被课程或区域抽测使用，不能解除情境绑定");
            }
            if (q.getContextId() != null) {
                affectedContexts.add(q.getContextId());
                contextMapper.clearQuestionContext(qid);
            }
        }
        for (Long ctxId : affectedContexts) {
            if (contextMapper.countQuestionsByContextId(ctxId) == 0) {
                contextMapper.deleteById(ctxId);
            }
        }
    }

    public static void validateContextBody(BizQuestionContext ctx)
    {
        if (ctx == null) throw new ServiceException("情境材料不能为空");
        QuestionMedia media = QuestionMediaCodec.normalize(ctx.getMedia());
        boolean hasOptionImg = media.options.values().stream().anyMatch(list -> list != null && !list.isEmpty());
        if (hasOptionImg) throw new ServiceException("情境配图仅支持正文图片");
        String content = ctx.getContent() == null ? "" : ctx.getContent().trim();
        if (content.isEmpty() && media.stem.isEmpty()) {
            throw new ServiceException("情境材料文字和图片不能同时为空");
        }
        if (content.getBytes(StandardCharsets.UTF_8).length > 65000) {
            throw new ServiceException("情境正文过长");
        }
    }

    private static String trimToNull(String value, int maxLen)
    {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return null;
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }

    public static class BindRequest
    {
        public Long contextId;
        public String title;
        public String content;
        public QuestionMedia media;
        public List<Long> questionIds;
    }
}
