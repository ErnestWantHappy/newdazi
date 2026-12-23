package com.ruoyi.business.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.ruoyi.business.config.ClassroomRoomKey;
import com.ruoyi.business.domain.BizLessonClassQuestion;
import com.ruoyi.business.domain.BizLessonQuestion;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.business.mapper.BizLessonClassQuestionMapper;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.StringUtils;

/**
 * 维护“课程模板题目”与“班级实际学习题目”的隔离。
 *
 * 已产生作答的班级不能静默换题；未开始或历史班级分别采用新的课程模板和原锁定快照。
 */
@Service
public class LessonClassQuestionBindingService
{
    private static final String SOURCE_CURRENT = "CURRENT_COPY";
    private static final String SOURCE_BLOCKED_EDIT = "BLOCKED_EDIT";

    @Autowired
    private BizLessonClassQuestionMapper bindingMapper;

    @Autowired
    private BizLessonQuestionMapper lessonQuestionMapper;

    /** 与课程保存共用课程行锁；所有会写入作答事实的事务必须先取得该锁。 */
    @Transactional(rollbackFor = Exception.class)
    public void lockLessonForWrite(Long lessonId)
    {
        if (lessonId != null)
        {
            bindingMapper.lockLesson(lessonId);
        }
    }

    /** 固定按“课程 → 当前指派”的顺序加锁，避免与学生交卷或换题保存交叉死锁。 */
    @Transactional(rollbackFor = Exception.class)
    public void lockClassForWrite(Long lessonId, Long deptId, String entryYear, String classCode)
    {
        if (lessonId == null || deptId == null || StringUtils.isBlank(entryYear)
                || StringUtils.isBlank(classCode))
        {
            return;
        }
        String year = entryYear.trim();
        String normalizedClass = normalizeClassCode(classCode);
        bindingMapper.lockLesson(lessonId);
        bindingMapper.lockCurrentAssignment(lessonId, deptId, year, normalizedClass);
    }

    @Transactional(rollbackFor = Exception.class)
    public List<BizLessonClassQuestion> ensureBinding(Long lessonId, Long deptId,
                                                       String entryYear, String classCode)
    {
        if (lessonId == null || deptId == null || StringUtils.isBlank(entryYear)
                || StringUtils.isBlank(classCode))
        {
            return Collections.emptyList();
        }
        String year = entryYear.trim();
        String normalizedClass = normalizeClassCode(classCode);
        List<BizLessonClassQuestion> existing = bindingMapper.selectByClass(
                lessonId, deptId, year, normalizedClass);
        if (existing != null && !existing.isEmpty())
        {
            boolean hasUnlockedRow = existing.stream().anyMatch(row -> row.getLockedAt() == null);
            if (!hasUnlockedRow)
            {
                return existing;
            }
            if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                    || bindingMapper.countClassEvidence(lessonId, deptId, year, normalizedClass) <= 0)
            {
                return existing;
            }
            lockClassForWrite(lessonId, deptId, year, normalizedClass);
            existing = bindingMapper.selectByClass(lessonId, deptId, year, normalizedClass);
            if (existing != null && existing.stream().anyMatch(row -> row.getLockedAt() == null)
                    && bindingMapper.countClassEvidence(lessonId, deptId, year, normalizedClass) > 0)
            {
                bindingMapper.lockByClass(lessonId, deptId, year, normalizedClass);
                return bindingMapper.selectByClass(lessonId, deptId, year, normalizedClass);
            }
            return existing == null ? Collections.emptyList() : existing;
        }
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly())
        {
            return Collections.emptyList();
        }
        lockClassForWrite(lessonId, deptId, year, normalizedClass);
        existing = bindingMapper.selectByClass(lessonId, deptId, year, normalizedClass);
        if (existing != null && !existing.isEmpty())
        {
            if (existing.stream().anyMatch(row -> row.getLockedAt() == null)
                    && bindingMapper.countClassEvidence(lessonId, deptId, year, normalizedClass) > 0)
            {
                bindingMapper.lockByClass(lessonId, deptId, year, normalizedClass);
                return bindingMapper.selectByClass(lessonId, deptId, year, normalizedClass);
            }
            return existing;
        }
        List<BizLessonQuestion> current = lessonQuestionMapper.selectByLessonId(lessonId);
        insertMissing(lessonId, deptId, year, normalizedClass,
                current, SOURCE_CURRENT, "binding-service");
        if (bindingMapper.countClassEvidence(lessonId, deptId, year, normalizedClass) > 0)
        {
            bindingMapper.lockByClass(lessonId, deptId, year, normalizedClass);
        }
        return bindingMapper.selectByClass(lessonId, deptId, year, normalizedClass);
    }

    @Transactional(rollbackFor = Exception.class)
    public List<BizLessonQuestionDetailVo> selectPracticalQuestions(Long lessonId, Long deptId,
                                                                    String entryYear, String classCode)
    {
        return selectQuestionsForClass(lessonId, deptId, entryYear, classCode);
    }

    @Transactional(rollbackFor = Exception.class)
    public List<BizLessonQuestionDetailVo> selectQuestionsForClass(Long lessonId, Long deptId,
                                                                   String entryYear, String classCode)
    {
        if (lessonId == null || deptId == null || StringUtils.isBlank(entryYear)
                || StringUtils.isBlank(classCode))
        {
            return Collections.emptyList();
        }
        List<BizLessonClassQuestion> bindings = ensureBinding(lessonId, deptId, entryYear, classCode);
        if ((bindings == null || bindings.isEmpty())
                && TransactionSynchronizationManager.isCurrentTransactionReadOnly())
        {
            return lessonQuestionMapper.selectDetailsByLessonId(lessonId);
        }
        return lessonQuestionMapper.selectDetailsByLessonAndClass(
                lessonId, deptId, entryYear.trim(), normalizeClassCode(classCode));
    }

    @Transactional(rollbackFor = Exception.class)
    public BizLessonQuestionDetailVo findQuestion(Long lessonId, Long questionId,
                                                   Long deptId, String entryYear, String classCode)
    {
        if (lessonId == null || questionId == null || deptId == null
                || StringUtils.isBlank(entryYear) || StringUtils.isBlank(classCode))
        {
            return null;
        }
        return selectPracticalQuestions(lessonId, deptId, entryYear, classCode).stream()
                .filter(item -> questionId.equals(item.getQuestionId()))
                .filter(item -> "practical".equalsIgnoreCase(item.getQuestionType()))
                .findFirst()
                .orElse(null);
    }

    public BizLessonQuestionDetailVo findQuestionForStudent(Long studentId, Long lessonId, Long questionId)
    {
        return lessonQuestionMapper.selectPracticalQuestionForStudent(studentId, lessonId, questionId);
    }

    /**
     * 在删除课程模板旧关联前保存各班原绑定，并阻止仍有作答的当前班级被静默换题。
     */
    @Transactional(rollbackFor = Exception.class)
    public void prepareQuestionChange(Long lessonId, Long deptId, String entryYear,
                                      List<BizLessonQuestion> previousRelations,
                                      List<BizLessonQuestion> newRelations,
                                      Collection<String> remainAssignedClasses,
                                      String operator)
    {
        if (lessonId == null || deptId == null || StringUtils.isBlank(entryYear))
        {
            return;
        }
        String year = entryYear.trim();
        Set<String> assigned = remainAssignedClasses == null
                ? Collections.emptySet()
                : remainAssignedClasses.stream().filter(StringUtils::isNotBlank)
                    .map(this::normalizeClassCode).collect(Collectors.toSet());
        bindingMapper.lockLesson(lessonId);
        List<Map<String, Object>> scopes = bindingMapper.selectClassScopes(lessonId, deptId, year);
        Set<Long> oldIds = questionIds(previousRelations);
        Set<Long> newIds = questionIds(newRelations);
        boolean questionSetChanged = !oldIds.equals(newIds);
        List<String> blockedClasses = new ArrayList<>();
        Map<String, Boolean> evidenceByClass = new HashMap<>();
        Map<String, Set<Long>> boundIdsByClass = new HashMap<>();

        if (scopes != null)
        {
            for (Map<String, Object> scope : scopes)
            {
                String classCode = normalizeClassCode(stringValue(scope.get("classCode")));
                if (intValue(scope.get("currentAssigned")) == 1 && StringUtils.isNotBlank(classCode))
                {
                    bindingMapper.lockCurrentAssignment(lessonId, deptId, year, classCode);
                }
            }
            for (Map<String, Object> scope : scopes)
            {
                String classCode = normalizeClassCode(stringValue(scope.get("classCode")));
                if (StringUtils.isBlank(classCode))
                {
                    continue;
                }
                List<BizLessonClassQuestion> rows = bindingMapper.selectByClass(
                        lessonId, deptId, year, classCode);
                boolean evidence = bindingMapper.countClassEvidence(
                        lessonId, deptId, year, classCode) > 0;
                boolean alreadyLocked = rows != null && rows.stream()
                        .anyMatch(row -> row.getLockedAt() != null);
                if ((rows == null || rows.isEmpty()) && (evidence || alreadyLocked))
                {
                    insertMissing(lessonId, deptId, year, classCode, previousRelations,
                            SOURCE_CURRENT, operator);
                    rows = bindingMapper.selectByClass(lessonId, deptId, year, classCode);
                }
                Set<Long> boundIds = new LinkedHashSet<>();
                if (rows != null)
                {
                    for (BizLessonClassQuestion row : rows)
                    {
                        if (row != null && row.getQuestionId() != null)
                        {
                            boundIds.add(row.getQuestionId());
                        }
                    }
                }
                boundIdsByClass.put(classCode, boundIds);
                boolean effectiveEvidence = evidence || alreadyLocked;
                evidenceByClass.put(classCode, effectiveEvidence);
                boolean currentAssigned = intValue(scope.get("currentAssigned")) == 1;
                if (questionSetChanged && effectiveEvidence && currentAssigned && assigned.contains(classCode))
                {
                    blockedClasses.add(classCode);
                }
            }
        }
        if (!blockedClasses.isEmpty())
        {
            Collections.sort(blockedClasses);
            throw new ServiceException("班级" + String.join("、", blockedClasses)
                    + "已有作答，不能直接更换课程题目；请先推进或解除该班当前课程，再更换题目");
        }

        if (scopes == null)
        {
            return;
        }
        for (Map<String, Object> scope : scopes)
        {
            String classCode = normalizeClassCode(stringValue(scope.get("classCode")));
            boolean evidence = Boolean.TRUE.equals(evidenceByClass.get(classCode));
            if (evidence)
            {
                bindingMapper.lockByClass(lessonId, deptId, year, classCode);
                Set<Long> classBoundIds = boundIdsByClass.getOrDefault(classCode, Collections.emptySet());
                if (assigned.contains(classCode) && !questionSetChanged
                        && (classBoundIds.isEmpty() || classBoundIds.equals(newIds)))
                {
                    updateCommonQuestionMeta(lessonId, deptId, year, classCode, newRelations);
                }
            }
            else
            {
                bindingMapper.deleteByClass(lessonId, deptId, year, classCode);
                if (assigned.contains(classCode))
                {
                    insertMissing(lessonId, deptId, year, classCode, newRelations,
                            SOURCE_BLOCKED_EDIT, operator);
                }
            }
        }
    }

    /**
     * 保存完成并重建指派后，为本次新指派班级建立基线；已有历史绑定保持不变。
     */
    @Transactional(rollbackFor = Exception.class)
    public void syncAssignedBindings(Long lessonId, Long deptId, String entryYear, String operator)
    {
        if (lessonId == null || deptId == null || StringUtils.isBlank(entryYear))
        {
            return;
        }
        bindingMapper.lockLesson(lessonId);
        List<Map<String, Object>> scopes = bindingMapper.selectClassScopes(
                lessonId, deptId, entryYear.trim());
        if (scopes == null)
        {
            return;
        }
        for (Map<String, Object> scope : scopes)
        {
            if (intValue(scope.get("currentAssigned")) != 1)
            {
                continue;
            }
            String classCode = normalizeClassCode(stringValue(scope.get("classCode")));
            if (StringUtils.isBlank(classCode))
            {
                continue;
            }
            List<BizLessonClassQuestion> rows = bindingMapper.selectByClass(
                    lessonId, deptId, entryYear.trim(), classCode);
            if (rows != null && !rows.isEmpty())
            {
                continue;
            }
            insertMissing(lessonId, deptId, entryYear.trim(), classCode,
                    lessonQuestionMapper.selectByLessonId(lessonId), SOURCE_CURRENT, operator);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteByLessonId(Long lessonId)
    {
        if (lessonId != null)
        {
            bindingMapper.deleteByLessonId(lessonId);
            bindingMapper.deleteMigrationByLessonId(lessonId);
        }
    }

    private void insertMissing(Long lessonId, Long deptId, String entryYear, String classCode,
                               List<BizLessonQuestion> sourceRelations, String source, String operator)
    {
        if (sourceRelations == null || sourceRelations.isEmpty())
        {
            return;
        }
        Date now = new Date();
        List<BizLessonClassQuestion> rows = sourceRelations.stream()
                .filter(Objects::nonNull)
                .filter(item -> item.getQuestionId() != null)
                .map(item -> {
                    BizLessonClassQuestion row = new BizLessonClassQuestion();
                    row.setLessonId(lessonId);
                    row.setDeptId(deptId);
                    row.setEntryYear(entryYear);
                    row.setClassCode(classCode);
                    row.setQuestionId(item.getQuestionId());
                    row.setQuestionScore(item.getQuestionScore());
                    row.setOrderNum(item.getOrderNum() == null ? 0L : item.getOrderNum());
                    row.setTypingDurationOverride(item.getTypingDurationOverride());
                    row.setSource(source);
                    row.setCreateBy(operator);
                    row.setCreateTime(now);
                    row.setUpdateTime(now);
                    return row;
                }).collect(Collectors.toList());
        if (!rows.isEmpty())
        {
            bindingMapper.batchInsertIgnore(rows);
        }
    }

    private void updateCommonQuestionMeta(Long lessonId, Long deptId, String year, String classCode,
                                          List<BizLessonQuestion> relations)
    {
        Map<Long, BizLessonQuestion> byQuestion = new LinkedHashMap<>();
        if (relations != null)
        {
            for (BizLessonQuestion relation : relations)
            {
                if (relation != null && relation.getQuestionId() != null)
                {
                    byQuestion.put(relation.getQuestionId(), relation);
                }
            }
        }
        for (Map.Entry<Long, BizLessonQuestion> entry : byQuestion.entrySet())
        {
            BizLessonQuestion relation = entry.getValue();
            bindingMapper.updateQuestionMeta(lessonId, deptId, year, classCode,
                    entry.getKey(), relation.getQuestionScore(),
                    relation.getOrderNum() == null ? 0L : relation.getOrderNum(),
                    relation.getTypingDurationOverride());
        }
    }

    private Set<Long> questionIds(List<BizLessonQuestion> relations)
    {
        if (relations == null || relations.isEmpty())
        {
            return Collections.emptySet();
        }
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (BizLessonQuestion relation : relations)
        {
            if (relation != null && relation.getQuestionId() != null)
            {
                ids.add(relation.getQuestionId());
            }
        }
        return ids;
    }

    private String normalizeClassCode(String classCode)
    {
        String normalized = ClassroomRoomKey.normalizeClassCode(classCode);
        return normalized == null ? "" : normalized;
    }

    private String stringValue(Object value)
    {
        return value == null ? "" : String.valueOf(value);
    }

    private int intValue(Object value)
    {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }
}
