package com.ruoyi.business.domain.vo;

import com.ruoyi.business.domain.BizLessonQuestion;

/**
 * 课程题目关联详情 - 视图对象
 * (比 BizLessonQuestion 多了题干和题型)
 */
public class BizLessonQuestionDetailVo extends BizLessonQuestion {
    private String mediaJson;
    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getMediaJson() { return mediaJson; }
    public void setMediaJson(String value) { mediaJson = value; }
    public com.ruoyi.business.domain.QuestionMedia getMedia() { return com.ruoyi.business.utils.QuestionMediaCodec.parse(mediaJson); }
    private String questionContent;
    private String questionType;
    
    // 选项字段
    private String optionA;
    private String optionB;
    private String optionC;
    private String optionD;
    private String answer;
    
    // 评分项列表
    private java.util.List<com.ruoyi.business.domain.BizScoringItem> scoringItems;
    
    // 打字题字段
    private Integer typingDuration;
    private Integer wordCount;
    
    // 附件路径
    private String previewPath;
    private String filePath;  // 操作题素材文件路径

    /** 操作题允许提交的扩展名CSV */
    private String practicalAllowedExtensions;

    /** 操作题作答方式：FILE 文件作品，PYTHON 在线 Python 编程 */
    private String practicalMode;

    /** 图片作品最多张数 */
    private Integer practicalImageMaxCount;

    /** 是否来自换题前的班级历史绑定 */
    private Boolean historical;

    /** 班级题目快照是否已经锁定 */
    private Boolean bindingLocked;

    // 错题本相关
    private String studentAnswer;
    private String analysis;

    /** 所属情境 */
    private Long contextId;
    private Integer contextOrder;
    private String contextTitle;
    private String contextContent;
    private String contextMediaJson;
    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getContextMediaJson() { return contextMediaJson; }
    public void setContextMediaJson(String value) { contextMediaJson = value; }
    public com.ruoyi.business.domain.QuestionMedia getContextMedia() { return com.ruoyi.business.utils.QuestionMediaCodec.parse(contextMediaJson); }

    public Long getContextId() { return contextId; }
    public void setContextId(Long contextId) { this.contextId = contextId; }
    public Integer getContextOrder() { return contextOrder; }
    public void setContextOrder(Integer contextOrder) { this.contextOrder = contextOrder; }
    public String getContextTitle() { return contextTitle; }
    public void setContextTitle(String contextTitle) { this.contextTitle = contextTitle; }
    public String getContextContent() { return contextContent; }
    public void setContextContent(String contextContent) { this.contextContent = contextContent; }

    public String getQuestionContent() {
        return questionContent;
    }

    public void setQuestionContent(String questionContent) {
        this.questionContent = questionContent;
    }

    public String getQuestionType() {
        return questionType;
    }

    public void setQuestionType(String questionType) {
        this.questionType = questionType;
    }

    public String getOptionA() {
        return optionA;
    }

    public void setOptionA(String optionA) {
        this.optionA = optionA;
    }

    public String getOptionB() {
        return optionB;
    }

    public void setOptionB(String optionB) {
        this.optionB = optionB;
    }

    public String getOptionC() {
        return optionC;
    }

    public void setOptionC(String optionC) {
        this.optionC = optionC;
    }

    public String getOptionD() {
        return optionD;
    }

    public void setOptionD(String optionD) {
        this.optionD = optionD;
    }

    public String getAnswer() {
        return answer;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
    }

    public Integer getTypingDuration() {
        return typingDuration;
    }

    public void setTypingDuration(Integer typingDuration) {
        this.typingDuration = typingDuration;
    }

    public Integer getWordCount() {
        return wordCount;
    }

    public void setWordCount(Integer wordCount) {
        this.wordCount = wordCount;
    }

    public String getPreviewPath() {
        return previewPath;
    }

    public void setPreviewPath(String previewPath) {
        this.previewPath = previewPath;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public String getPracticalAllowedExtensions() { return practicalAllowedExtensions; }
    public void setPracticalAllowedExtensions(String practicalAllowedExtensions) { this.practicalAllowedExtensions = practicalAllowedExtensions; }

    public String getPracticalMode() { return practicalMode; }
    public void setPracticalMode(String practicalMode) { this.practicalMode = practicalMode; }

    public Integer getPracticalImageMaxCount() { return practicalImageMaxCount; }
    public void setPracticalImageMaxCount(Integer practicalImageMaxCount) { this.practicalImageMaxCount = practicalImageMaxCount; }

    public Boolean getHistorical() { return historical; }
    public void setHistorical(Boolean historical) { this.historical = historical; }

    public Boolean getBindingLocked() { return bindingLocked; }
    public void setBindingLocked(Boolean bindingLocked) { this.bindingLocked = bindingLocked; }

    public String getStudentAnswer() {
        return studentAnswer;
    }

    public void setStudentAnswer(String studentAnswer) {
        this.studentAnswer = studentAnswer;
    }

    public String getAnalysis() {
        return analysis;
    }

    public void setAnalysis(String analysis) {
        this.analysis = analysis;
    }

    public java.util.List<com.ruoyi.business.domain.BizScoringItem> getScoringItems() {
        return scoringItems;
    }

    public void setScoringItems(java.util.List<com.ruoyi.business.domain.BizScoringItem> scoringItems) {
        this.scoringItems = scoringItems;
    }
}
