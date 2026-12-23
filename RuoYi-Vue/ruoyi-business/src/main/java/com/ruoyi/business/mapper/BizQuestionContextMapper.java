package com.ruoyi.business.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.BizQuestionContext;

/**
 * 题库共用情境 Mapper 接口
 */
public interface BizQuestionContextMapper
{
    BizQuestionContext selectById(Long contextId);

    BizQuestionContext selectForUpdate(Long contextId);

    int insertContext(BizQuestionContext context);

    int updateContext(BizQuestionContext context);

    int deleteById(Long contextId);

    List<BizQuestion> selectQuestionsByContextId(Long contextId);

    int updateQuestionContext(@Param("questionId") Long questionId,
                              @Param("contextId") Long contextId,
                              @Param("contextOrder") Integer contextOrder);

    int clearQuestionContext(Long questionId);

    int countQuestionsByContextId(Long contextId);

    int countContextMediaReference(@Param("contextId") Long contextId, @Param("imageId") Long imageId);
}
