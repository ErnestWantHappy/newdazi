package com.ruoyi.business.utils;

import static org.junit.jupiter.api.Assertions.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.common.exception.ServiceException;

class QuestionGroupShuffleUtilTest
{
    private BizLessonQuestionDetailVo choice(long id, int score, Long contextId, Integer contextOrder)
    {
        BizLessonQuestionDetailVo vo = new BizLessonQuestionDetailVo();
        vo.setQuestionId(id);
        vo.setQuestionType("choice");
        vo.setQuestionScore((long) score);
        vo.setContextId(contextId);
        vo.setContextOrder(contextOrder);
        return vo;
    }

    private List<BizLessonQuestionDetailVo> samplePool()
    {
        return Arrays.asList(
                choice(1L, 10, null, null),
                choice(2L, 10, null, null),
                choice(12L, 10, 100L, 2),
                choice(11L, 10, 100L, 1),
                choice(21L, 10, 200L, 1),
                choice(22L, 10, 200L, 2)
        );
    }

    @Test
    void mode1KeepsContextGroupsContiguousAndOrdered()
    {
        List<BizLessonQuestionDetailVo> result = QuestionGroupShuffleUtil.selectAndShuffleChoices(
                samplePool(), 1, 0, 0, 12345L);
        assertEquals(6, result.size());
        int idx11 = indexOf(result, 11L);
        assertEquals(12L, result.get(idx11 + 1).getQuestionId());
        int idx21 = indexOf(result, 21L);
        assertEquals(22L, result.get(idx21 + 1).getQuestionId());
    }

    @Test
    void mode2DrawsStandaloneAndContextGroupsAndValidates100Score()
    {
        List<BizLessonQuestionDetailVo> result = QuestionGroupShuffleUtil.selectAndShuffleChoices(
                samplePool(), 2, 1, 1, 67890L);
        assertEquals(3, result.size());
        assertEquals(1, result.stream().filter(q -> q.getContextId() == null).count());
        List<BizLessonQuestionDetailVo> ctx = new ArrayList<>();
        for (BizLessonQuestionDetailVo q : result) if (q.getContextId() != null) ctx.add(q);
        assertEquals(2, ctx.size());
        assertEquals(ctx.get(0).getContextId(), ctx.get(1).getContextId());
        assertEquals(1, ctx.get(0).getContextOrder());
        assertEquals(2, ctx.get(1).getContextOrder());

        long effective = QuestionGroupShuffleUtil.calculateChoiceEffectiveScore(samplePool(), 2, 1, 1);
        assertEquals(30L, effective);
    }

    @Test
    void mode2ZeroContextCountIncludesAllContextGroups()
    {
        List<BizLessonQuestionDetailVo> result = QuestionGroupShuffleUtil.selectAndShuffleChoices(
                samplePool(), 2, 1, 0, 999L);
        assertEquals(5, result.size());
        assertEquals(1, result.stream().filter(q -> q.getContextId() == null).count());
        assertEquals(4, result.stream().filter(q -> q.getContextId() != null).count());
        assertEquals(50L, QuestionGroupShuffleUtil.calculateChoiceEffectiveScore(samplePool(), 2, 1, 0));
    }

    @Test
    void mode2RejectsMismatchedContextGroupScoresWhenDrawingSubsets()
    {
        List<BizLessonQuestionDetailVo> uneven = Arrays.asList(
                choice(1L, 10, null, null),
                choice(11L, 10, 100L, 1),
                choice(12L, 10, 100L, 2), // 20分
                choice(21L, 15, 200L, 1)  // 15分
        );
        assertThrows(ServiceException.class,
                () -> QuestionGroupShuffleUtil.calculateChoiceEffectiveScore(uneven, 2, 0, 1));
    }

    private int indexOf(List<BizLessonQuestionDetailVo> list, long id)
    {
        for (int i = 0; i < list.size(); i++) if (list.get(i).getQuestionId() == id) return i;
        return -1;
    }
}
