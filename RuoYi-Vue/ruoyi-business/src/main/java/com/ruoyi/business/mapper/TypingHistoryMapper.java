package com.ruoyi.business.mapper;

import java.util.Map;
import org.apache.ibatis.annotations.Param;

/**
 * 打字题正式提交历史。只按同一学生、同一题目、同一题面内容聚合，
 * 题面修改后不拿旧内容的速度做比较。
 */
public interface TypingHistoryMapper
{
    Map<String, Object> selectSummary(@Param("studentId") Long studentId,
                                      @Param("questionId") Long questionId,
                                      @Param("contentHash") String contentHash);

    int insertRecord(Map<String, Object> record);
}
