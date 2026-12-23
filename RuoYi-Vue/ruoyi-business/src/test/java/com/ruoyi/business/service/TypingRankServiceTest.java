package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.business.domain.BizLessonAssignment;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.domain.dto.TypingRankEntry;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.BizLessonMapper;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
import com.ruoyi.business.mapper.BizTeacherClassMapper;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.system.mapper.SysDeptMapper;

/** 打字榜返回前三和“自己附近”，关闭时不能读取旧榜单。 */
class TypingRankServiceTest
{
    private TypingRankService service;
    private RedisCache redisCache;
    private RedisTemplate redisTemplate;
    private HashOperations hashOperations;
    private BizLessonAssignmentMapper assignmentMapper;
    private BizLessonQuestionMapper lessonQuestionMapper;
    private BizLessonMapper lessonMapper;
    private BizTeacherClassMapper teacherClassMapper;
    private SysDeptMapper deptMapper;

    @BeforeEach
    void setUp()
    {
        service = new TypingRankService();
        redisCache = new RedisCache();
        redisTemplate = org.mockito.Mockito.mock(RedisTemplate.class);
        hashOperations = org.mockito.Mockito.mock(HashOperations.class);
        redisCache.redisTemplate = redisTemplate;
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);

        assignmentMapper = org.mockito.Mockito.mock(BizLessonAssignmentMapper.class);
        lessonQuestionMapper = org.mockito.Mockito.mock(BizLessonQuestionMapper.class);
        lessonMapper = org.mockito.Mockito.mock(BizLessonMapper.class);
        teacherClassMapper = org.mockito.Mockito.mock(BizTeacherClassMapper.class);
        deptMapper = org.mockito.Mockito.mock(SysDeptMapper.class);
        ReflectionTestUtils.setField(service, "redisCache", redisCache);
        ReflectionTestUtils.setField(service, "assignmentMapper", assignmentMapper);
        ReflectionTestUtils.setField(service, "lessonQuestionMapper", lessonQuestionMapper);
        ReflectionTestUtils.setField(service, "lessonMapper", lessonMapper);
        ReflectionTestUtils.setField(service, "teacherClassMapper", teacherClassMapper);
        ReflectionTestUtils.setField(service, "deptMapper", deptMapper);
    }

    @Test
    void snapshotReturnsTopThreeAndNearbyAroundSelf() throws Exception
    {
        BizStudent student = student(5L);
        when(assignmentMapper.selectCurrentAssignment("2024", "1", 9L)).thenReturn(assignment(1));
        when(lessonQuestionMapper.selectDetailsByLessonId(55L)).thenReturn(Collections.singletonList(typingQuestion()));
        when(deptMapper.selectDeptById(9L)).thenReturn(null);
        Map<Object, Object> raw = new LinkedHashMap<Object, Object>();
        int[] scores = new int[] { 100, 90, 80, 75, 70, 60, 50, 40 };
        ObjectMapper json = new ObjectMapper();
        for (int i = 0; i < scores.length; i++)
        {
            TypingRankEntry entry = entry((long) (i + 1), scores[i], 100 - i);
            raw.put(String.valueOf(i + 1), json.writeValueAsString(entry));
        }
        when(hashOperations.entries(anyString())).thenReturn(raw);

        Map<String, Object> snapshot = service.snapshot(student, 55L, 77L);

        List<TypingRankEntry> top = (List<TypingRankEntry>) snapshot.get("top");
        List<TypingRankEntry> nearby = (List<TypingRankEntry>) snapshot.get("nearby");
        assertEquals(8, snapshot.get("total"));
        assertEquals(5, snapshot.get("selfRank"));
        assertEquals(70, snapshot.get("selfScore"));
        assertEquals(3, top.size());
        assertEquals(1, top.get(0).getRank());
        assertEquals(3, top.get(2).getRank());
        assertEquals(5, nearby.size());
        assertEquals(4, nearby.get(0).getRank());
        assertEquals(8, nearby.get(4).getRank());
        assertEquals(Boolean.TRUE, nearby.get(1).getSelf());
    }

    @Test
    void disabledRankDoesNotReadRedisEntries()
    {
        when(assignmentMapper.selectCurrentAssignment("2024", "1", 9L)).thenReturn(assignment(0));
        when(lessonQuestionMapper.selectDetailsByLessonId(55L)).thenReturn(Collections.singletonList(typingQuestion()));
        when(deptMapper.selectDeptById(9L)).thenReturn(null);

        Map<String, Object> snapshot = service.snapshot(student(5L), 55L, 77L);

        assertEquals(Boolean.FALSE, snapshot.get("enabled"));
        assertNotNull(snapshot.get("message"));
        verify(hashOperations, never()).entries(anyString());
    }

    @Test
    void retryReportKeepsConfirmedFormalScoreUntilSurpassed() throws Exception
    {
        ValueOperations valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("typing-rank:start:9:2024:1:55:77:5")).thenReturn(System.currentTimeMillis() - 60_000L);
        when(assignmentMapper.selectCurrentAssignment("2024", "1", 9L)).thenReturn(assignment(1));
        when(lessonQuestionMapper.selectDetailsByLessonId(55L)).thenReturn(Collections.singletonList(typingQuestion()));
        when(deptMapper.selectDeptById(9L)).thenReturn(null);

        TypingRankEntry confirmed = entry(5L, 10, 40);
        confirmed.setAccuracyRate(100.0);
        confirmed.setFinalResult(true);
        ObjectMapper json = new ObjectMapper();
        when(hashOperations.get("typing-rank:list:9:2024:1:55:77", "5"))
                .thenReturn(json.writeValueAsString(confirmed));

        // 1. 重打未交卷且仅敲了 2 个字：低于已确认最高正式成绩，不得把旧记录刷低。
        service.report(student(5L), 55L, 77L, "ab");
        verify(hashOperations, never()).put(anyString(), eq("5"), any());

        // 2. 重打在更短耗时内打完满分且速度更快（> 40 字/分）：超越原正式纪录，实时更新榜单。
        when(valueOps.get("typing-rank:start:9:2024:1:55:77:5")).thenReturn(System.currentTimeMillis() - 5_000L);
        service.report(student(5L), 55L, 77L, "abcdefghij");
        ArgumentCaptor<String> saved = ArgumentCaptor.forClass(String.class);
        verify(hashOperations).put(eq("typing-rank:list:9:2024:1:55:77"), eq("5"), saved.capture());
        TypingRankEntry updated = json.readValue(saved.getValue(), TypingRankEntry.class);
        assertEquals(Integer.valueOf(10), updated.getScore());
        assertTrue(updated.getTypingSpeed() > 40);
        assertEquals(Boolean.FALSE, updated.getFinalResult());
    }

    @Test
    void markFinalClearsStartKeySoLateReportCannotOverwriteFormalResult()
    {
        ValueOperations valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(assignmentMapper.selectCurrentAssignment("2024", "1", 9L)).thenReturn(assignment(1));
        when(lessonQuestionMapper.selectDetailsByLessonId(55L)).thenReturn(Collections.singletonList(typingQuestion()));
        when(deptMapper.selectDeptById(9L)).thenReturn(null);

        BizStudent student = student(5L);
        service.markFinal(student, 55L, 77L, 10, 60, 100.0, 100.0);
        verify(hashOperations).put(eq("typing-rank:list:9:2024:1:55:77"), eq("5"), anyString());
        verify(redisTemplate).delete("typing-rank:start:9:2024:1:55:77:5");

        when(valueOps.get("typing-rank:start:9:2024:1:55:77:5")).thenReturn(null);
        Map<String, Object> late = service.report(student, 55L, 77L, "abc");
        assertEquals(Boolean.FALSE, late.get("started"));
        verify(hashOperations, org.mockito.Mockito.times(1)).put(anyString(), eq("5"), any());
    }

    @Test
    void clearForRedoRemovesResetStudentsFromBothNormalizedAndRawClassKeys()
    {
        BizStudent s = student(5L);
        s.setClassCode("01");
        service.clearForRedo(9L, "2024", "1", 55L, Collections.singletonList(77L), Collections.singletonList(s));

        verify(hashOperations).delete("typing-rank:list:9:2024:1:55:77", "5");
        verify(hashOperations).delete("typing-rank:list:9:2024:01:55:77", "5");
        verify(redisTemplate).delete("typing-rank:start:9:2024:1:55:77:5");
        verify(redisTemplate).delete("typing-rank:start:9:2024:01:55:77:5");
    }

    private static BizStudent student(Long studentId)
    {
        BizStudent student = new BizStudent();
        student.setStudentId(studentId);
        student.setStudentNo("001");
        student.setStudentName("测试学生");
        student.setDeptId(9L);
        student.setEntryYear("2024");
        student.setClassCode("1");
        return student;
    }

    private static BizLessonAssignment assignment(int enabled)
    {
        BizLessonAssignment assignment = new BizLessonAssignment();
        assignment.setAssignmentId(100L);
        assignment.setLessonId(55L);
        assignment.setTypingRankEnabled(enabled);
        return assignment;
    }

    private static BizLessonQuestionDetailVo typingQuestion()
    {
        BizLessonQuestionDetailVo question = new BizLessonQuestionDetailVo();
        question.setQuestionId(77L);
        question.setQuestionType("typing");
        question.setQuestionContent("abcdefghij");
        question.setQuestionScore(10L);
        question.setTypingDuration(5);
        return question;
    }

    private static TypingRankEntry entry(Long studentId, int score, int speed)
    {
        TypingRankEntry entry = new TypingRankEntry();
        entry.setStudentId(studentId);
        entry.setStudentName("学生" + studentId);
        entry.setStudentNo(String.valueOf(studentId));
        entry.setScore(score);
        entry.setTypingSpeed(speed);
        entry.setAccuracyRate(90.0);
        entry.setCompletionRate(90.0);
        entry.setFinalResult(false);
        entry.setUpdatedAt(1000L + studentId);
        return entry;
    }
}
