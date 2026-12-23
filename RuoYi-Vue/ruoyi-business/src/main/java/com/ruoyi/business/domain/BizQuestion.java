package com.ruoyi.business.domain;

import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 统一题库表对象 biz_question (最终修正版)
 */
public class BizQuestion extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long questionId;

    private String mediaJson;
    private boolean mediaTouched;
    private String expectedSourceFingerprint;
    private String saveRequestId;
    private boolean safeMediaSave;
    public void allowMediaSave() { safeMediaSave = true; }
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isSafeMediaSave() { return safeMediaSave; }

    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getMediaJson() { return mediaJson; }
    public void setMediaJson(String value) { mediaJson = value; }
    public QuestionMedia getMedia() { return com.ruoyi.business.utils.QuestionMediaCodec.parse(mediaJson); }
    public void setMedia(QuestionMedia value) {
        mediaJson = com.ruoyi.business.utils.QuestionMediaCodec.write(com.ruoyi.business.utils.QuestionMediaCodec.normalize(value));
        mediaTouched = true;
    }
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isMediaTouched() { return mediaTouched; }
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    public String getSourceFingerprint() { return ("choice".equals(questionType) || "judgment".equals(questionType)) ? com.ruoyi.business.utils.QuestionMediaCodec.fingerprint(this) : null; }
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    public String getExpectedSourceFingerprint() { return expectedSourceFingerprint; }
    public void setExpectedSourceFingerprint(String value) { expectedSourceFingerprint = value; }
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    public String getSaveRequestId() { return saveRequestId; }
    public void setSaveRequestId(String value) { saveRequestId = value; }

    @Excel(name = "题目类型", readConverterExp = "choice=选择题,typing=打字题,judgment=判断题,选择题=choice,打字题=typing,判断题=judgment", combo = {"选择题", "判断题", "打字题"})
    private String questionType;

    @Excel(name = "题目内容")
    private String questionContent;

    @Excel(name = "年级", readConverterExp = "1=一年级,2=二年级,3=三年级,4=四年级,5=五年级,6=六年级,7=七年级,8=八年级,9=九年级,一年级=1,二年级=2,三年级=3,四年级=4,五年级=5,六年级=6,七年级=7,八年级=8,九年级=9", combo = {"一年级", "二年级", "三年级", "四年级", "五年级", "六年级", "七年级", "八年级", "九年级"})
    private Long grade;

    /** Python 题目难度：SIMPLE/MEDIUM/HARD；仅 Python 题使用。 */
    private String difficulty;

    /** 题库管理视图过滤：ALL/COMMON/PYTHON，不持久化。 */
    private String bankView;

    /** 以下字段来自 Python 配置联表，只用于题库列表展示。 */
    private String programmingTitle;
    private String knowledgePoints;
    private String validationStatus;
    private Integer testCaseCount;
    private String inputDescription;
    private String outputDescription;

    @Excel(name = "学期", readConverterExp = "0=上册,1=下册,上册=0,下册=1", combo = {"上册", "下册"})
    private String semester;

    /** 第几课 (1-15) */
    @Excel(name = "第几课")
    private Integer lessonNum;

    @Excel(name = "选项A")
    private String optionA;

    @Excel(name = "选项B")
    private String optionB;

    @Excel(name = "选项C")
    private String optionC;

    @Excel(name = "选项D")
    private String optionD;

    @Excel(name = "标准答案")
    private String answer;

    @Excel(name = "题目解析")
    private String analysis;

    private String filePath;

    /** 新增：预览文件路径 (由系统生成，无需Excel注解) */
    private String previewPath;

    @Excel(name = "是否公开", readConverterExp = "Y=是,N=否,是=Y,否=N", combo = {"是", "否"})
    private String isPublic;

    private Long creatorId;

    /** 打字时长(分钟) - 系统自动计算，无需导入 */
    private Integer typingDuration;

    private Integer wordCount;

    /** 预览状态：pending/converting/success/failed */
    private String previewStatus;

    /** 操作题允许提交的扩展名CSV */
    private String practicalAllowedExtensions;

    /** 操作题作答方式：FILE 文件作品，PYTHON 在线 Python 编程 */
    private String practicalMode;

    /** 图片作品最多张数 */
    private Integer practicalImageMaxCount;

    /** 起始文件、补充资源和教师参考答案 */
    private java.util.List<PracticalQuestionMaterial> practicalMaterials;

    /** P6: 评分项列表 */
    private java.util.List<BizScoringItem> scoringItems;

    /** 创建人昵称 */
    @Excel(name = "创建人")
    private String nickName;

    /** 所属情境ID */
    private Long contextId;

    /** 情境组内序号 */
    private Integer contextOrder;

    /** 情境短标题(联表只读) */
    private String contextTitle;

    /** 情境正文(联表只读) */
    private String contextContent;

    /** 情境图片JSON(联表只读) */
    private String contextMediaJson;

    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getContextMediaJson() { return contextMediaJson; }
    public void setContextMediaJson(String contextMediaJson) { this.contextMediaJson = contextMediaJson; }
    public QuestionMedia getContextMedia() { return com.ruoyi.business.utils.QuestionMediaCodec.parse(contextMediaJson); }
    public void setContextMedia(QuestionMedia value) {
        contextMediaJson = com.ruoyi.business.utils.QuestionMediaCodec.write(com.ruoyi.business.utils.QuestionMediaCodec.normalize(value));
    }

    public Long getContextId() { return contextId; }
    public void setContextId(Long contextId) { this.contextId = contextId; }

    public Integer getContextOrder() { return contextOrder; }
    public void setContextOrder(Integer contextOrder) { this.contextOrder = contextOrder; }

    public String getContextTitle() { return contextTitle; }
    public void setContextTitle(String contextTitle) { this.contextTitle = contextTitle; }

    public String getContextContent() { return contextContent; }
    public void setContextContent(String contextContent) { this.contextContent = contextContent; }

    public String getNickName() {
        return nickName;
    }

    public void setNickName(String nickName) {
        this.nickName = nickName;
    }

    // --- Getter and Setter methods ---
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

    public Long getGrade() {
        return grade;
    }

    public void setGrade(Long grade) {
        this.grade = grade;
    }

    public String getDifficulty() { return difficulty; }
    public void setDifficulty(String difficulty) { this.difficulty = difficulty; }
    public String getBankView() { return bankView; }
    public void setBankView(String bankView) { this.bankView = bankView; }
    public String getProgrammingTitle() { return programmingTitle; }
    public void setProgrammingTitle(String programmingTitle) { this.programmingTitle = programmingTitle; }
    public String getKnowledgePoints() { return knowledgePoints; }
    public void setKnowledgePoints(String knowledgePoints) { this.knowledgePoints = knowledgePoints; }
    public String getValidationStatus() { return validationStatus; }
    public void setValidationStatus(String validationStatus) { this.validationStatus = validationStatus; }
    public Integer getTestCaseCount() { return testCaseCount; }
    public void setTestCaseCount(Integer testCaseCount) { this.testCaseCount = testCaseCount; }
    public String getInputDescription() { return inputDescription; }
    public void setInputDescription(String inputDescription) { this.inputDescription = inputDescription; }
    public String getOutputDescription() { return outputDescription; }
    public void setOutputDescription(String outputDescription) { this.outputDescription = outputDescription; }

    public String getSemester() {
        return semester;
    }

    public void setSemester(String semester) {
        this.semester = semester;
    }

    public Integer getLessonNum() {
        return lessonNum;
    }

    public void setLessonNum(Integer lessonNum) {
        this.lessonNum = lessonNum;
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

    public String getIsPublic() {
        return isPublic;
    }

    public void setIsPublic(String isPublic) {
        this.isPublic = isPublic;
    }

    public Long getCreatorId() {
        return creatorId;
    }

    public void setCreatorId(Long creatorId) {
        this.creatorId = creatorId;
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

    public java.util.List<BizScoringItem> getScoringItems() {
        return scoringItems;
    }

    public void setScoringItems(java.util.List<BizScoringItem> scoringItems) {
        this.scoringItems = scoringItems;
    }

    public String getPreviewStatus() {
        return previewStatus;
    }

    public void setPreviewStatus(String previewStatus) {
        this.previewStatus = previewStatus;
    }

    public String getPracticalAllowedExtensions() { return practicalAllowedExtensions; }
    public void setPracticalAllowedExtensions(String practicalAllowedExtensions) { this.practicalAllowedExtensions = practicalAllowedExtensions; }

    public String getPracticalMode() { return practicalMode; }
    public void setPracticalMode(String practicalMode) { this.practicalMode = practicalMode; }

    public Integer getPracticalImageMaxCount() { return practicalImageMaxCount; }
    public void setPracticalImageMaxCount(Integer practicalImageMaxCount) { this.practicalImageMaxCount = practicalImageMaxCount; }

    public java.util.List<PracticalQuestionMaterial> getPracticalMaterials() { return practicalMaterials; }
    public void setPracticalMaterials(java.util.List<PracticalQuestionMaterial> practicalMaterials) { this.practicalMaterials = practicalMaterials; }

    @Override
    public String toString() {
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
                .append("questionId", getQuestionId())
                .append("questionType", getQuestionType())
                .append("questionContent", getQuestionContent())
                .append("grade", getGrade())
                .append("difficulty", getDifficulty())
                .append("semester", getSemester())
                .append("lessonNum", getLessonNum())
                .append("optionA", getOptionA())
                .append("optionB", getOptionB())
                .append("optionC", getOptionC())
                .append("optionD", getOptionD())
                .append("answer", getAnswer())
                .append("analysis", getAnalysis())
                .append("filePath", getFilePath())
                .append("previewPath", getPreviewPath())
                .append("practicalAllowedExtensions", getPracticalAllowedExtensions())
                .append("practicalMode", getPracticalMode())
                .append("practicalImageMaxCount", getPracticalImageMaxCount())
                .append("isPublic", getIsPublic())
                .append("creatorId", getCreatorId())
                .append("createBy", getCreateBy())
                .append("createTime", getCreateTime())
                .append("updateBy", getUpdateBy())
                .append("updateTime", getUpdateTime())
                .append("typingDuration",getTypingDuration())
                .append("wordCount",getWordCount())
                .toString();
    }
}
