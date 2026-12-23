package com.ruoyi.business.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.business.domain.BizLesson;
import com.ruoyi.business.domain.BizLessonAssignment;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.domain.dto.TypingRankEntry;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.BizLessonMapper;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
import com.ruoyi.business.mapper.BizTeacherClassMapper;
import com.ruoyi.business.util.AcademicYearUtils;
import com.ruoyi.business.util.TypingSpeedStats;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.mapper.SysDeptMapper;

/**
 * 课堂打字实时榜。
 *
 * <p>按“学校 + 入学年份 + 班号 + 当前课程 + 题目”隔离，只允许当前普通课的学生参与。
 * 实时进度由服务端按开始时间和正文重算，前端自报速度不落榜；正式交卷后同一学生改为正式成绩。
 * Redis 只保存课堂短时状态，正式成绩仍以答案表为准。</p>
 */
@Service
public class TypingRankService
{
    private static final Logger log = LoggerFactory.getLogger(TypingRankService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String START_PREFIX = "typing-rank:start:";
    private static final String LIST_PREFIX = "typing-rank:list:";
    private static final long TTL_HOURS = 12L;

    @Autowired private RedisCache redisCache;
    @Autowired private BizLessonAssignmentMapper assignmentMapper;
    @Autowired private BizLessonQuestionMapper lessonQuestionMapper;
    @Autowired private BizLessonMapper lessonMapper;
    @Autowired private BizTeacherClassMapper teacherClassMapper;
    @Autowired private SysDeptMapper deptMapper;
    @Autowired(required = false) private LessonClassQuestionBindingService questionBindingService;

    /** 学生点击开始打字时重置本轮的计时基准。 */
    public Map<String, Object> start(BizStudent student, Long lessonId, Long questionId)
    {
        Context context = resolveStudentContext(student, lessonId, questionId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enabled", context.rankEnabled);
        result.put("lessonId", lessonId);
        result.put("questionId", questionId);
        if (!context.rankEnabled) {
            result.put("message", "本节课未开启打字实时榜");
            return result;
        }
        long now = System.currentTimeMillis();
        redisCache.setCacheObject(startKey(context, student.getStudentId()), now, (int) TTL_HOURS, TimeUnit.HOURS);
        result.put("startedAt", now);
        result.put("durationSeconds", context.durationSeconds);
        return result;
    }

    /** 学生每 5 秒上报当前已输入正文，服务端重算预估分并返回最新榜单。 */
    public Map<String, Object> report(BizStudent student, Long lessonId, Long questionId, String answer)
    {
        Context context = resolveStudentContext(student, lessonId, questionId);
        if (!context.rankEnabled) return disabledSnapshot(context, questionId);
        if (answer == null || answer.isEmpty()) return snapshot(context, student.getStudentId());
        if (answer.length() > 20000) throw new ServiceException("打字内容过长，无法参与实时榜");

        Long startedAt = numberLong(redisCache.getCacheObject(startKey(context, student.getStudentId())));
        if (startedAt == null) {
            Map<String, Object> result = snapshot(context, student.getStudentId());
            result.put("started", false);
            result.put("message", "计时基准已过期，请重新点击开始打字");
            return result;
        }
        long elapsedSeconds = Math.max(1L, (System.currentTimeMillis() - startedAt) / 1000L);
        elapsedSeconds = Math.min(elapsedSeconds, context.durationSeconds);

        int correctCount = TypingSpeedStats.countCorrectPrefix(context.question.getQuestionContent(), answer);
        TypingSpeedStats stats = TypingSpeedStats.resolve(
                correctCount, answer.length(), context.originalLength, (int) elapsedSeconds);
        int provisionalScore = resolveScore(context, correctCount, answer.length());

        TypingRankEntry entry = new TypingRankEntry();
        entry.setStudentId(student.getStudentId());
        entry.setStudentName(student.getStudentName());
        entry.setStudentNo(student.getStudentNo());
        entry.setScore(provisionalScore);
        entry.setTypingSpeed(stats.getTypingSpeed());
        entry.setAccuracyRate(stats.getAccuracyRate());
        entry.setCompletionRate(stats.getCompletionRate());
        entry.setFinalResult(false);
        entry.setUpdatedAt(System.currentTimeMillis());
        TypingRankEntry existing = readStudentEntry(context, student.getStudentId());
        // 自主重打期间以已确认的最高正式成绩保底，仅当新进度超越旧纪录时才更新榜单。
        if (existing == null || !Boolean.TRUE.equals(existing.getFinalResult())
                || comparePerformance(entry, existing) > 0) {
            putEntry(context, entry);
        }

        Map<String, Object> result = snapshot(context, student.getStudentId());
        result.put("started", true);
        result.put("elapsedSeconds", elapsedSeconds);
        return result;
    }

    /** 正式交卷后覆盖实时预估值，并清除本轮计时基准防止迟到的 5 秒上报倒灌。 */
    public void markFinal(BizStudent student, Long lessonId, Long questionId, Integer score,
                          Integer typingSpeed, Double accuracyRate, Double completionRate)
    {
        if (student == null || lessonId == null || questionId == null) return;
        try {
            Context context = resolveStudentContext(student, lessonId, questionId);
            if (!context.rankEnabled) return;
            TypingRankEntry entry = new TypingRankEntry();
            entry.setStudentId(student.getStudentId());
            entry.setStudentName(student.getStudentName());
            entry.setStudentNo(student.getStudentNo());
            entry.setScore(score == null ? 0 : score);
            entry.setTypingSpeed(typingSpeed);
            entry.setAccuracyRate(accuracyRate);
            entry.setCompletionRate(completionRate);
            entry.setFinalResult(true);
            entry.setUpdatedAt(System.currentTimeMillis());
            putEntry(context, entry);
            redisCache.deleteObject(startKey(context, student.getStudentId()));
        } catch (Exception e) {
            // 实时榜不能反向影响正式交卷结果。
            log.warn("课堂打字榜正式成绩同步失败，studentId={}, lessonId={}, questionId={}",
                    student.getStudentId(), lessonId, questionId, e);
        }
    }

    /** 教师安排打字重做后清理指定学生在实时榜中的旧记录与计时基准，不影响重做主事务。 */
    public void clearForRedo(Long deptId, String entryYear, String normalizedClassCode,
                             Long lessonId, List<Long> questionIds, List<BizStudent> resetStudents)
    {
        if (deptId == null || entryYear == null || lessonId == null
                || questionIds == null || questionIds.isEmpty()
                || resetStudents == null || resetStudents.isEmpty()) {
            return;
        }
        try {
            String year = entryYear.trim();
            java.util.Set<String> classCodes = new java.util.LinkedHashSet<>();
            if (normalizedClassCode != null && !normalizedClassCode.trim().isEmpty()) {
                classCodes.add(normalizedClassCode.trim());
            }
            List<String> studentIdStrings = new ArrayList<>();
            for (BizStudent student : resetStudents) {
                if (student == null || student.getStudentId() == null) continue;
                studentIdStrings.add(String.valueOf(student.getStudentId()));
                if (student.getClassCode() != null && !student.getClassCode().trim().isEmpty()) {
                    classCodes.add(student.getClassCode().trim());
                }
            }
            if (studentIdStrings.isEmpty() || classCodes.isEmpty()) return;
            Object[] hashFields = studentIdStrings.toArray(new Object[0]);
            for (String code : classCodes) {
                for (Long questionId : questionIds) {
                    if (questionId == null) continue;
                    String list = LIST_PREFIX + deptId + ':' + year + ':' + code + ':' + lessonId + ':' + questionId;
                    redisCache.redisTemplate.opsForHash().delete(list, hashFields);
                    for (String studentId : studentIdStrings) {
                        String start = START_PREFIX + deptId + ':' + year + ':' + code + ':' + lessonId + ':' + questionId + ':' + studentId;
                        redisCache.deleteObject(start);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("教师安排打字重做后清理旧排行榜失败，lessonId={}", lessonId, e);
        }
    }

    public Map<String, Object> snapshot(BizStudent student, Long lessonId, Long questionId)
    {
        Context context = resolveStudentContext(student, lessonId, questionId);
        if (!context.rankEnabled) return disabledSnapshot(context, questionId);
        return snapshot(context, student.getStudentId());
    }

    public Map<String, Object> teacherSetting(Long userId, Long deptId, Long lessonId,
                                              String entryYear, String classCode)
    {
        Context context = resolveTeacherContext(userId, deptId, lessonId, entryYear, classCode);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enabled", context.rankEnabled);
        result.put("hasTyping", context.hasTyping);
        result.put("lessonId", lessonId);
        result.put("entryYear", entryYear);
        result.put("classCode", classCode);
        return result;
    }

    public Map<String, Object> updateTeacherSetting(Long userId, Long deptId, Long lessonId,
                                                    String entryYear, String classCode, boolean enabled)
    {
        Context context = resolveTeacherContext(userId, deptId, lessonId, entryYear, classCode);
        int updated = assignmentMapper.updateTypingRankEnabled(context.assignment.getAssignmentId(), enabled);
        if (updated == 0) throw new ServiceException("实时榜开关保存失败，请重试");
        if (!enabled) {
            // 关闭后不再展示旧榜单；重新开启时从新一轮打字重新积累。
            java.util.Collection<String> keys = redisCache.scanKeys(
                    LIST_PREFIX + context.deptId + ':' + context.entryYear + ':' + context.classCode
                            + ':' + context.lessonId + ":*", 200L);
            if (keys != null && !keys.isEmpty()) redisCache.deleteObject(keys);
        }
        return teacherSetting(userId, deptId, lessonId, entryYear, classCode);
    }

    private Context resolveStudentContext(BizStudent student, Long lessonId, Long questionId)
    {
        if (student == null || student.getDeptId() == null || student.getEntryYear() == null
                || student.getClassCode() == null) {
            throw new ServiceException("学生班级信息不完整");
        }
        if (lessonId == null) throw new ServiceException("课程参数错误");
        BizLessonAssignment current = assignmentMapper.selectCurrentAssignment(
                student.getEntryYear(), student.getClassCode(), student.getDeptId());
        if (current == null || !lessonId.equals(current.getLessonId())) {
            throw new ServiceException("仅当前课程可参与打字实时榜");
        }
        return buildContext(student.getDeptId(), student.getEntryYear(), student.getClassCode(),
                current, lessonId, questionId);
    }

    private Context resolveTeacherContext(Long userId, Long deptId, Long lessonId,
                                          String entryYear, String classCode)
    {
        if (lessonId == null || entryYear == null || classCode == null) throw new ServiceException("班级或课程参数不完整");
        BizLesson lesson = lessonMapper.selectBizLessonByLessonId(lessonId);
        if (lesson == null || lesson.getDeptId() == null || !lesson.getDeptId().equals(deptId)) {
            throw new ServiceException("课程不存在或不属于当前学校");
        }
        if (!SecurityUtils.isAdmin(userId)
                && teacherClassMapper.countManagedClass(userId, deptId, entryYear.trim(), classCode.trim()) <= 0) {
            throw new ServiceException("只能设置自己任教班级的打字榜");
        }
        BizLessonAssignment current = assignmentMapper.selectCurrentAssignment(entryYear.trim(), classCode.trim(), deptId);
        if (current == null || !lessonId.equals(current.getLessonId())) {
            throw new ServiceException("只能设置班级当前课程的打字榜");
        }
        Context context = buildContext(deptId, entryYear.trim(), classCode.trim(), current, lessonId, null);
        if (!context.hasTyping) throw new ServiceException("本节课没有打字题，无法开启实时榜");
        return context;
    }

    private Context buildContext(Long deptId, String entryYear, String classCode,
                                 BizLessonAssignment assignment, Long lessonId, Long questionId)
    {
        Context context = new Context();
        context.deptId = deptId;
        context.entryYear = entryYear;
        context.classCode = classCode;
        context.lessonId = lessonId;
        context.assignment = assignment;
        context.rankEnabled = !Integer.valueOf(0).equals(assignment.getTypingRankEnabled());
        List<BizLessonQuestionDetailVo> questions = questionBindingService == null
                ? lessonQuestionMapper.selectDetailsByLessonId(lessonId)
                : questionBindingService.selectQuestionsForClass(
                        lessonId, deptId, entryYear, classCode);
        context.hasTyping = false;
        if (questions != null) {
            for (BizLessonQuestionDetailVo q : questions) {
                if (!"typing".equalsIgnoreCase(q.getQuestionType())) continue;
                context.hasTyping = true;
                if (questionId != null && questionId.equals(q.getQuestionId())) {
                    context.question = q;
                    context.originalLength = q.getQuestionContent() == null ? 0 : q.getQuestionContent().length();
                    context.durationSeconds = (q.getTypingDuration() == null || q.getTypingDuration() <= 0
                            ? 5 : q.getTypingDuration()) * 60;
                }
            }
        }
        if (questionId != null && context.question == null) {
            throw new ServiceException("题目不是当前课程的打字题");
        }
        context.baseSpeed = resolveBaseSpeed(entryYear, deptId);
        return context;
    }

    private int resolveScore(Context context, int correctCount, int completedCount)
    {
        if (context.question.getQuestionScore() == null || context.question.getQuestionScore().doubleValue() <= 0) return 0;
        int durationMinutes = context.durationSeconds / 60;
        int targetCount = Math.min(context.baseSpeed * durationMinutes, context.originalLength);
        if (targetCount <= 0) targetCount = Math.max(1, context.originalLength);
        double speedFactor = Math.min((double) correctCount / targetCount, 1.0);
        double accuracy = completedCount <= 0 ? 0 : (double) correctCount / completedCount;
        int score = (int) Math.round(context.question.getQuestionScore().doubleValue() * speedFactor * accuracy);
        return Math.max(0, Math.min(score, context.question.getQuestionScore().intValue()));
    }

    private int resolveBaseSpeed(String entryYear, Long deptId)
    {
        SysDept dept = deptMapper.selectDeptById(deptId);
        String gradeName = AcademicYearUtils.resolveGradeName(
                entryYear, dept == null ? "1" : dept.getSchoolType(), LocalDate.now());
        if (gradeName == null) return 40;
        return gradeName.matches(".*[一二三四五六]年级.*") || gradeName.matches(".*[1-6]年级.*") ? 20 : 40;
    }

    private TypingRankEntry readStudentEntry(Context context, Long studentId)
    {
        if (studentId == null || context.question == null) return null;
        try {
            Object raw = redisCache.redisTemplate.opsForHash().get(
                    listKey(context, context.question.getQuestionId()), String.valueOf(studentId));
            if (raw == null) return null;
            return JSON.readValue(String.valueOf(raw), TypingRankEntry.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static int comparePerformance(TypingRankEntry candidate, TypingRankEntry existing)
    {
        int scoreCmp = Integer.compare(
                candidate.getScore() == null ? 0 : candidate.getScore(),
                existing.getScore() == null ? 0 : existing.getScore());
        if (scoreCmp != 0) return scoreCmp;
        int speedCmp = Integer.compare(
                candidate.getTypingSpeed() == null ? 0 : candidate.getTypingSpeed(),
                existing.getTypingSpeed() == null ? 0 : existing.getTypingSpeed());
        if (speedCmp != 0) return speedCmp;
        return Double.compare(
                candidate.getAccuracyRate() == null ? 0.0 : candidate.getAccuracyRate(),
                existing.getAccuracyRate() == null ? 0.0 : existing.getAccuracyRate());
    }

    private void putEntry(Context context, TypingRankEntry entry)
    {
        try {
            String key = listKey(context, context.question.getQuestionId());
            redisCache.redisTemplate.opsForHash().put(
                    key, String.valueOf(entry.getStudentId()), JSON.writeValueAsString(entry));
            redisCache.expire(key, TTL_HOURS, TimeUnit.HOURS);
        } catch (Exception e) {
            throw new ServiceException("实时榜写入失败，请稍后重试");
        }
    }

    private Map<String, Object> snapshot(Context context, Long selfStudentId)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enabled", true);
        result.put("lessonId", context.lessonId);
        result.put("questionId", context.question.getQuestionId());
        List<TypingRankEntry> entries = readEntries(context);
        entries.sort(Comparator
                .comparing(TypingRankEntry::getScore, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(TypingRankEntry::getTypingSpeed, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(TypingRankEntry::getAccuracyRate, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(TypingRankEntry::getUpdatedAt, Comparator.nullsLast(Comparator.naturalOrder())));
        int selfIndex = -1;
        for (int i = 0; i < entries.size(); i++) {
            TypingRankEntry entry = entries.get(i);
            entry.setRank(i + 1);
            entry.setSelf(selfStudentId != null && selfStudentId.equals(entry.getStudentId()));
            if (Boolean.TRUE.equals(entry.getSelf()) && selfIndex < 0) selfIndex = i;
        }
        List<TypingRankEntry> top = new ArrayList<>();
        for (int i = 0; i < Math.min(3, entries.size()); i++) top.add(entries.get(i));
        List<TypingRankEntry> nearby = new ArrayList<>();
        if (selfIndex >= 0) {
            int start = Math.max(3, selfIndex - 3);
            int end = Math.min(entries.size() - 1, selfIndex + 3);
            for (int i = start; i <= end; i++) nearby.add(entries.get(i));
        }
        result.put("total", entries.size());
        result.put("top", top);
        result.put("nearby", nearby);
        result.put("selfRank", selfIndex < 0 ? null : selfIndex + 1);
        result.put("selfScore", selfIndex < 0 ? null : entries.get(selfIndex).getScore());
        result.put("updatedAt", System.currentTimeMillis());
        return result;
    }

    private List<TypingRankEntry> readEntries(Context context)
    {
        List<TypingRankEntry> entries = new ArrayList<>();
        try {
            Map<Object, Object> raw = redisCache.redisTemplate.opsForHash()
                    .entries(listKey(context, context.question.getQuestionId()));
            if (raw == null) return entries;
            for (Object value : raw.values()) {
                if (value == null) continue;
                try {
                    entries.add(JSON.readValue(String.valueOf(value), TypingRankEntry.class));
                } catch (Exception ignored) {
                    // 单个损坏条目不能拖垮整张榜单。
                }
            }
        } catch (Exception e) {
            log.warn("读取课堂打字榜失败，lessonId={}, questionId={}", context.lessonId,
                    context.question == null ? null : context.question.getQuestionId(), e);
        }
        return entries;
    }

    private Map<String, Object> disabledSnapshot(Context context, Long questionId)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enabled", false);
        result.put("lessonId", context.lessonId);
        result.put("questionId", questionId);
        result.put("message", "本节课未开启打字实时榜");
        return result;
    }

    private String startKey(Context context, Long studentId)
    {
        return START_PREFIX + context.deptId + ':' + context.entryYear + ':' + context.classCode
                + ':' + context.lessonId + ':' + context.question.getQuestionId() + ':' + studentId;
    }

    private String listKey(Context context, Long questionId)
    {
        return LIST_PREFIX + context.deptId + ':' + context.entryYear + ':' + context.classCode
                + ':' + context.lessonId + ':' + questionId;
    }

    private static Long numberLong(Object value)
    {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).longValue();
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static final class Context
    {
        private Long deptId;
        private String entryYear;
        private String classCode;
        private Long lessonId;
        private BizLessonAssignment assignment;
        private BizLessonQuestionDetailVo question;
        private boolean rankEnabled;
        private boolean hasTyping;
        private int originalLength;
        private int durationSeconds;
        private int baseSpeed;
    }
}
