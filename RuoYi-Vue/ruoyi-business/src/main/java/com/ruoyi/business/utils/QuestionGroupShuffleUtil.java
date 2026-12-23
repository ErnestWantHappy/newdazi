package com.ruoyi.business.utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.common.exception.ServiceException;

/**
 * 统一处理含共用情境的选择题分组排序、随机抽取与 100 分有效总分校验。
 * 同一 contextId 的选择题视为不可拆散的整体块，组内始终按 contextOrder 顺序排列。
 */
public final class QuestionGroupShuffleUtil
{
    private QuestionGroupShuffleUtil() { }

    public static class ChoicePools
    {
        public final List<BizLessonQuestionDetailVo> standalone = new ArrayList<>();
        public final List<List<BizLessonQuestionDetailVo>> contextGroups = new ArrayList<>();
    }

    public static ChoicePools splitChoices(List<BizLessonQuestionDetailVo> choiceQuestions)
    {
        ChoicePools pools = new ChoicePools();
        if (choiceQuestions == null || choiceQuestions.isEmpty()) {
            return pools;
        }
        Map<Long, List<BizLessonQuestionDetailVo>> grouped = new LinkedHashMap<>();
        for (BizLessonQuestionDetailVo q : choiceQuestions) {
            if (q == null) continue;
            if (q.getContextId() == null) {
                pools.standalone.add(q);
            } else {
                grouped.computeIfAbsent(q.getContextId(), k -> new ArrayList<>()).add(q);
            }
        }
        Comparator<BizLessonQuestionDetailVo> inGroupOrder = Comparator
                .comparing((BizLessonQuestionDetailVo q) -> q.getContextOrder() == null ? Integer.MAX_VALUE : q.getContextOrder())
                .thenComparing(q -> q.getOrderNum() == null ? Long.MAX_VALUE : q.getOrderNum())
                .thenComparing(q -> q.getQuestionId() == null ? Long.MAX_VALUE : q.getQuestionId());
        for (List<BizLessonQuestionDetailVo> group : grouped.values()) {
            group.sort(inGroupOrder);
            pools.contextGroups.add(group);
        }
        return pools;
    }

    /**
     * 计算选择题池在指定出题模式下的有效总分；当模式 2 存在部分抽取时强制要求池内分值一致。
     */
    public static long calculateChoiceEffectiveScore(List<BizLessonQuestionDetailVo> choiceQuestions,
                                                     int shuffleMode,
                                                     Integer randomChoiceCount,
                                                     Integer randomContextCount)
    {
        return calculateChoiceEffectiveScore(choiceQuestions, shuffleMode, randomChoiceCount, randomContextCount, true);
    }

    public static long calculateChoiceEffectiveScore(List<BizLessonQuestionDetailVo> choiceQuestions,
                                                     int shuffleMode,
                                                     Integer randomChoiceCount,
                                                     Integer randomContextCount,
                                                     boolean strictCountBounds)
    {
        ChoicePools pools = splitChoices(choiceQuestions);
        int choiceCount = randomChoiceCount == null ? 0 : randomChoiceCount;
        int contextCount = randomContextCount == null ? 0 : randomContextCount;
        if (choiceCount < 0 || contextCount < 0) {
            throw new ServiceException("随机抽题数量不能为负数");
        }
        if (shuffleMode != 2) {
            long total = 0L;
            for (BizLessonQuestionDetailVo q : pools.standalone) total += scoreOf(q);
            for (List<BizLessonQuestionDetailVo> group : pools.contextGroups) total += groupScore(group);
            return total;
        }

        long total = 0L;
        if (strictCountBounds && choiceCount > pools.standalone.size()) {
            throw new ServiceException("普通选择题随机抽取数量超过可用题数");
        }
        if (choiceCount > 0 && choiceCount < pools.standalone.size()) {
            long firstScore = scoreOf(pools.standalone.get(0));
            for (BizLessonQuestionDetailVo q : pools.standalone) {
                if (scoreOf(q) != firstScore) {
                    throw new ServiceException("随机抽题模式下，普通选择题分值必须一致");
                }
            }
            total += (long) choiceCount * firstScore;
        } else {
            for (BizLessonQuestionDetailVo q : pools.standalone) total += scoreOf(q);
        }

        if (strictCountBounds && contextCount > pools.contextGroups.size()) {
            throw new ServiceException("情境题组随机抽取数量超过可用情境组数");
        }
        if (contextCount > 0 && contextCount < pools.contextGroups.size()) {
            long firstGroupScore = groupScore(pools.contextGroups.get(0));
            for (List<BizLessonQuestionDetailVo> group : pools.contextGroups) {
                if (groupScore(group) != firstGroupScore) {
                    throw new ServiceException("随机抽取情境组时，参与互抽的各情境组总分必须一致");
                }
            }
            total += (long) contextCount * firstGroupScore;
        } else {
            for (List<BizLessonQuestionDetailVo> group : pools.contextGroups) total += groupScore(group);
        }
        return total;
    }

    /**
     * 按出题模式生成学生端可见的选择题列表（同情境组始终连续且内部不乱序）。
     */
    public static List<BizLessonQuestionDetailVo> selectAndShuffleChoices(List<BizLessonQuestionDetailVo> choiceQuestions,
                                                                           int shuffleMode,
                                                                           Integer randomChoiceCount,
                                                                           Integer randomContextCount,
                                                                           long seed)
    {
        if (choiceQuestions == null || choiceQuestions.isEmpty()) {
            return new ArrayList<>();
        }
        if (shuffleMode == 0) {
            // 固定顺序时也把同情境的题目归拢到首次出现位置，避免被其他单题插队
            List<List<BizLessonQuestionDetailVo>> blocks = new ArrayList<>();
            Map<Long, List<BizLessonQuestionDetailVo>> seenGroups = new LinkedHashMap<>();
            ChoicePools pools = splitChoices(choiceQuestions);
            for (List<BizLessonQuestionDetailVo> group : pools.contextGroups) {
                seenGroups.put(group.get(0).getContextId(), group);
            }
            java.util.Set<Long> emitted = new java.util.HashSet<>();
            for (BizLessonQuestionDetailVo q : choiceQuestions) {
                if (q == null) continue;
                if (q.getContextId() == null) {
                    blocks.add(Collections.singletonList(q));
                } else if (emitted.add(q.getContextId())) {
                    blocks.add(seenGroups.get(q.getContextId()));
                }
            }
            return flatten(blocks);
        }

        ChoicePools pools = splitChoices(choiceQuestions);
        List<BizLessonQuestionDetailVo> pickedStandalone = new ArrayList<>(pools.standalone);
        List<List<BizLessonQuestionDetailVo>> pickedGroups = new ArrayList<>(pools.contextGroups);

        if (shuffleMode == 2) {
            Collections.shuffle(pickedStandalone, new Random(seed));
            Collections.shuffle(pickedGroups, new Random(seed + 17L));
            int choiceLimit = randomChoiceCount == null ? 0 : randomChoiceCount;
            if (choiceLimit > 0 && choiceLimit < pickedStandalone.size()) {
                pickedStandalone = new ArrayList<>(pickedStandalone.subList(0, choiceLimit));
            }
            int contextLimit = randomContextCount == null ? 0 : randomContextCount;
            if (contextLimit > 0 && contextLimit < pickedGroups.size()) {
                pickedGroups = new ArrayList<>(pickedGroups.subList(0, contextLimit));
            }
        }

        List<List<BizLessonQuestionDetailVo>> blocks = new ArrayList<>();
        for (BizLessonQuestionDetailVo q : pickedStandalone) {
            blocks.add(Collections.singletonList(q));
        }
        blocks.addAll(pickedGroups);
        Collections.shuffle(blocks, new Random(shuffleMode == 2 ? seed + 31L : seed));
        return flatten(blocks);
    }

    private static List<BizLessonQuestionDetailVo> flatten(List<List<BizLessonQuestionDetailVo>> blocks)
    {
        List<BizLessonQuestionDetailVo> result = new ArrayList<>();
        for (List<BizLessonQuestionDetailVo> block : blocks) {
            if (block != null) result.addAll(block);
        }
        return result;
    }

    private static long scoreOf(BizLessonQuestionDetailVo q)
    {
        return q.getQuestionScore() == null ? 0L : q.getQuestionScore();
    }

    private static long groupScore(List<BizLessonQuestionDetailVo> group)
    {
        long total = 0L;
        for (BizLessonQuestionDetailVo q : group) total += scoreOf(q);
        return total;
    }
}
