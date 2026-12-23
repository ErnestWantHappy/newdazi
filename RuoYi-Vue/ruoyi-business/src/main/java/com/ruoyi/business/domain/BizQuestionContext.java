package com.ruoyi.business.domain;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.ruoyi.business.utils.QuestionMediaCodec;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 题库共用情境材料对象 biz_question_context
 */
public class BizQuestionContext extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long contextId;
    private String title;
    private String content;
    private String mediaJson;
    private Long creatorId;
    private List<BizQuestion> questions;

    public Long getContextId() { return contextId; }
    public void setContextId(Long contextId) { this.contextId = contextId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    @JsonIgnore
    public String getMediaJson() { return mediaJson; }
    public void setMediaJson(String mediaJson) { this.mediaJson = mediaJson; }

    public QuestionMedia getMedia() { return QuestionMediaCodec.parse(mediaJson); }
    public void setMedia(QuestionMedia value) {
        this.mediaJson = QuestionMediaCodec.write(QuestionMediaCodec.normalize(value));
    }

    public Long getCreatorId() { return creatorId; }
    public void setCreatorId(Long creatorId) { this.creatorId = creatorId; }

    public List<BizQuestion> getQuestions() { return questions; }
    public void setQuestions(List<BizQuestion> questions) { this.questions = questions; }
}
