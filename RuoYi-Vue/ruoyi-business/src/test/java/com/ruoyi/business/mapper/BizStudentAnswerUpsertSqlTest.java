package com.ruoyi.business.mapper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import org.junit.jupiter.api.Test;

class BizStudentAnswerUpsertSqlTest
{
    @Test
    void keepBestScoreTieBreaksBySpeedAndAccuracyInSafeEvaluationOrder() throws Exception
    {
        String xml;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("mapper/business/BizStudentAnswerMapper.xml")) {
            assertNotNull(in, "应能在 classpath 读取 BizStudentAnswerMapper.xml");
            try (Scanner scanner = new Scanner(in, StandardCharsets.UTF_8.name()).useDelimiter("\\A")) {
                xml = scanner.hasNext() ? scanner.next() : "";
            }
        }
        int start = xml.indexOf("id=\"upsertAnswer\"");
        int end = xml.indexOf("</insert>", start);
        assertTrue(start > 0 && end > start);
        String upsert = xml.substring(start, end);

        assertTrue(upsert.contains("COALESCE(VALUES(typing_speed), -1) &gt; COALESCE(typing_speed, -1)"));
        assertTrue(upsert.contains("COALESCE(VALUES(accuracy_rate), -1) &gt; COALESCE(accuracy_rate, -1)"));

        int studentAnswerPos = upsert.indexOf("student_answer = IF(#{keepBestScore}");
        int completionPos = upsert.indexOf("completion_rate = IF(#{keepBestScore}");
        int accuracyPos = upsert.indexOf("accuracy_rate = IF(#{keepBestScore}");
        int speedPos = upsert.indexOf("typing_speed = IF(#{keepBestScore}");
        int scorePos = upsert.indexOf("score = IF(#{keepBestScore}");

        assertTrue(studentAnswerPos > 0 && completionPos > 0);
        assertTrue(completionPos < accuracyPos, "completion_rate 必须在 accuracy_rate 之前更新");
        assertTrue(studentAnswerPos < accuracyPos, "student_answer 必须在 accuracy_rate 之前更新");
        assertTrue(accuracyPos < speedPos, "accuracy_rate 必须在 typing_speed 之前更新");
        assertTrue(speedPos < scorePos, "typing_speed 必须在 score 之前更新");
        assertFalse(upsert.substring(speedPos, scorePos).contains("accuracy_rate"),
                "typing_speed 更新时不得再读取已被改写的 accuracy_rate");
    }
}
