package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.BizStudentAnswer;
import com.ruoyi.business.mapper.TypingHistoryMapper;

/** 打字历史只按同学生、同题、同题面内容比较，且记录失败不能反向影响正式交卷。 */
class TypingHistoryServiceTest
{
    private TypingHistoryService service;
    private TypingHistoryMapper mapper;

    @BeforeEach
    void setUp()
    {
        service = new TypingHistoryService();
        mapper = org.mockito.Mockito.mock(TypingHistoryMapper.class);
        ReflectionTestUtils.setField(service, "mapper", mapper);
    }

    @Test
    void contentHashUsesNormalizedContent()
    {
        String straight = service.contentHash("It's orange.");
        String curly = service.contentHash("It’s orange.");

        assertNotNull(straight);
        assertEquals(64, straight.length());
        assertEquals(straight, curly);
        assertNotEquals(straight, service.contentHash("It is orange."));
        assertNull(service.contentHash(null));
    }

    @Test
    void firstAttemptHasNoHistoricalBest()
    {
        Map<String, Object> summary = service.summary(1L, 2L, "abc");

        assertEquals(0, summary.get("attemptCount"));
        assertNull(summary.get("bestSpeed"));
    }

    @Test
    void summaryReturnsPreviousAttemptCountAndBestSpeed()
    {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("attemptCount", 3L);
        row.put("bestSpeed", 88);
        when(mapper.selectSummary(1L, 2L, "abc")).thenReturn(row);

        Map<String, Object> summary = service.summary(1L, 2L, "abc");

        assertEquals(3, summary.get("attemptCount"));
        assertEquals(88, summary.get("bestSpeed"));
    }

    @Test
    void appendWritesServerRecomputedStats()
    {
        Date submitTime = new Date(1700000000000L);
        BizStudentAnswer answer = new BizStudentAnswer();
        answer.setStudentId(1L);
        answer.setLessonId(2L);
        answer.setQuestionId(3L);
        answer.setTypingContentHash("hash");
        answer.setScore(91);
        answer.setTypingSpeed(67);
        answer.setAccuracyRate(98.5);
        answer.setCompletionRate(100.0);
        answer.setAnswerTime(42);
        answer.setTypingCompletedCount(120);
        answer.setTypingCorrectCount(118);
        answer.setSubmitTime(submitTime);

        service.append(answer);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(mapper).insertRecord(captor.capture());
        Map<String, Object> record = captor.getValue();
        assertEquals(1L, record.get("studentId"));
        assertEquals(2L, record.get("lessonId"));
        assertEquals(3L, record.get("questionId"));
        assertEquals("hash", record.get("contentHash"));
        assertEquals(91, record.get("score"));
        assertEquals(67, record.get("typingSpeed"));
        assertEquals(98.5, record.get("accuracyRate"));
        assertEquals(100.0, record.get("completionRate"));
        assertEquals(42, record.get("timeSpentSeconds"));
        assertEquals(120, record.get("completedCount"));
        assertEquals(118, record.get("correctCount"));
        assertEquals(submitTime, record.get("submitTime"));
    }

    @Test
    void historyInsertFailureDoesNotBreakFormalSubmission()
    {
        BizStudentAnswer answer = new BizStudentAnswer();
        answer.setStudentId(1L);
        answer.setLessonId(2L);
        answer.setQuestionId(3L);
        answer.setTypingContentHash("hash");
        answer.setTypingSpeed(60);
        doThrow(new IllegalStateException("history unavailable"))
                .when(mapper).insertRecord(anyMap());

        assertDoesNotThrow(() -> service.append(answer));
        verify(mapper).insertRecord(anyMap());
    }
}
