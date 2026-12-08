package com.ruoyi.business.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.business.domain.BizStudentAnswer;
import com.ruoyi.business.mapper.TypingHistoryMapper;
import com.ruoyi.business.utils.TypingContentNormalizer;

/**
 * 打字题历史对比：正式提交后追加一条记录，并按题面内容哈希查询历史最高速度。
 * 速度仍取服务端由正文重算的 typingSpeed，不采信前端自报。
 */
@Service
public class TypingHistoryService
{
    private static final Logger log = LoggerFactory.getLogger(TypingHistoryService.class);

    @Autowired private TypingHistoryMapper mapper;

    public String contentHash(String original)
    {
        String normalized = TypingContentNormalizer.normalize(original);
        if (normalized == null) return null;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(normalized.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) hex.append(String.format("%02x", b & 0xff));
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("无法计算打字题内容哈希", e);
        }
    }

    public Map<String, Object> summary(Long studentId, Long questionId, String contentHash)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("attemptCount", 0);
        result.put("bestSpeed", null);
        if (studentId == null || questionId == null || contentHash == null) return result;
        Map<String, Object> row = mapper.selectSummary(studentId, questionId, contentHash);
        if (row == null) return result;
        Integer attemptCount = number(row.get("attemptCount"));
        if (attemptCount != null) result.put("attemptCount", attemptCount);
        Integer bestSpeed = number(row.get("bestSpeed"));
        if (bestSpeed != null) result.put("bestSpeed", bestSpeed);
        return result;
    }

    public void append(BizStudentAnswer answer)
    {
        if (answer == null || answer.getTypingContentHash() == null || answer.getTypingSpeed() == null) return;
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("studentId", answer.getStudentId());
        record.put("lessonId", answer.getLessonId());
        record.put("questionId", answer.getQuestionId());
        record.put("contentHash", answer.getTypingContentHash());
        record.put("score", answer.getScore());
        record.put("typingSpeed", answer.getTypingSpeed());
        record.put("accuracyRate", answer.getAccuracyRate());
        record.put("completionRate", answer.getCompletionRate());
        record.put("timeSpentSeconds", answer.getAnswerTime());
        record.put("completedCount", answer.getTypingCompletedCount());
        record.put("correctCount", answer.getTypingCorrectCount());
        record.put("submitTime", answer.getSubmitTime() == null ? new Date() : answer.getSubmitTime());
        try {
            mapper.insertRecord(record);
        } catch (Exception e) {
            // 历史对比是辅助信息，不能因为记录表异常把已经成功的正式交卷改判为失败。
            log.warn("打字历史记录写入失败，studentId={}, questionId={}, lessonId={}",
                    answer.getStudentId(), answer.getQuestionId(), answer.getLessonId(), e);
        }
    }

    private static Integer number(Object value)
    {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).intValue();
        try {
            return Integer.valueOf(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
