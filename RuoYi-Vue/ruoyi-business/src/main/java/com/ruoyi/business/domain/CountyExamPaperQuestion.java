package com.ruoyi.business.domain;

/**
 * 区域抽测学生试卷题目快照。
 */
public class CountyExamPaperQuestion {
    private String mediaJson;
    public String getMediaJson() { return mediaJson; }
    public void setMediaJson(String value) { mediaJson = value; }
    private Long contextId;
    private Integer contextOrder;
    private String contextContent;
    private String contextMediaJson;
    public Long getContextId() { return contextId; }
    public void setContextId(Long contextId) { this.contextId = contextId; }
    public Integer getContextOrder() { return contextOrder; }
    public void setContextOrder(Integer contextOrder) { this.contextOrder = contextOrder; }
    public String getContextContent() { return contextContent; }
    public void setContextContent(String contextContent) { this.contextContent = contextContent; }
    public String getContextMediaJson() { return contextMediaJson; }
    public void setContextMediaJson(String contextMediaJson) { this.contextMediaJson = contextMediaJson; }
    private Long paperQuestionId;
    private Long examId;
    private Long studentId;
    private Long questionId;
    private String questionType;
    private String questionContent;
    private String optionA;
    private String optionB;
    private String optionC;
    private String optionD;
    private String answer;
    private String analysis;
    private Integer questionScore;
    private Integer orderNum;
    private Integer typingDuration;
    private Integer wordCount;
    private String filePath;
    private String previewPath;

    public Long getPaperQuestionId() {
        return paperQuestionId;
    }

    public void setPaperQuestionId(Long paperQuestionId) {
        this.paperQuestionId = paperQuestionId;
    }

    public Long getExamId() {
        return examId;
    }

    public void setExamId(Long examId) {
        this.examId = examId;
    }

    public Long getStudentId() {
        return studentId;
    }

    public void setStudentId(Long studentId) {
        this.studentId = studentId;
    }

    public Long getQuestionId() {
        return questionId;
    }

    public void setQuestionId(Long questionId) {
        this.questionId = questionId;
    }

    public String getQuestionType() {
        return questionType;
    }

    public void setQuestionType(String questionType) {
        this.questionType = questionType;
    }

    public String getQuestionContent() {
        return questionContent;
    }

    public void setQuestionContent(String questionContent) {
        this.questionContent = questionContent;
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

    public String getAnalysis() {
        return analysis;
    }

    public void setAnalysis(String analysis) {
        this.analysis = analysis;
    }

    public Integer getQuestionScore() {
        return questionScore;
    }

    public void setQuestionScore(Integer questionScore) {
        this.questionScore = questionScore;
    }

    public Integer getOrderNum() {
        return orderNum;
    }

    public void setOrderNum(Integer orderNum) {
        this.orderNum = orderNum;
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

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public String getPreviewPath() {
        return previewPath;
    }

    public void setPreviewPath(String previewPath) {
        this.previewPath = previewPath;
    }
}
