package com.ruoyi.business.domain;

import java.util.List;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;

/**
 * 课程/作业信息表对象 biz_lesson
 * * @author ruoyi
 * @date 2025-08-18
 */
public class BizLesson extends BaseEntity
{
    private String lessonScope;
    public String getLessonScope() { return lessonScope; }
    public void setLessonScope(String value) { lessonScope=value; }

    private static final long serialVersionUID = 1L;

    /** 课程ID */
    private Long lessonId;

    /** 课程/作业标题 */
    private String lessonTitle;

    /** 年级 (例如: 1, 2, 3, 4, 5, 6) */
    private Long grade;

    /** 课程永久所属的入学年份；grade 是创建时快照，课程归届不能依赖它反推。 */
    private String entryYear;

    /** 学期 (0上册, 1下册) */
    private String semester;

    /** 第几课 (例如: 1, 2, 3) */
    private Integer lessonNum;

    /** 创建教师ID */
    private Long creatorId;

    /** 所属学校ID */
    @Excel(name = "所属学校ID")
    private Long deptId;

    /** 使用状态：0=正常，1=已归档；归档只退出日常教学，不删除历史数据。 */
    private String status;

    /** 出题模式: 0=固定顺序, 1=随机排序, 2=随机抽取 */
    private Integer shuffleMode;

    /** 随机抽取选择题数量 (模式2时有效) */
    private Integer randomChoiceCount;

    /** 随机抽取判断题数量 (模式2时有效) */
    private Integer randomJudgmentCount;

    /** 随机抽取情境组数量 (模式2时有效) */
    private Integer randomContextCount;

    /**
     * 课程用途：assessment=测评课（默认），attendance=考勤课。
     * 考勤课允许 0 题、不绑导学单；后续加题后可升级为测评课。
     */
    private String lessonMode;

    /** 教师课堂说明（学生可见，考勤课常用） */
    private String teacherNote;

    /**
     * 是否开启自动推进下一课（仅测评课有效；考勤课强制关闭）。
     * 默认关闭；开启后默认阈值 50%、延迟 2 小时。
     */
    private Boolean autoAdvanceEnabled;

    /** 有成绩人数占班级比例阈值（30～100），达到后开始计延迟 */
    private Integer autoAdvanceThresholdPct;

    /** 达标后延迟小时数（0.5～24），再自动切换下一课指派 */
    private java.math.BigDecimal autoAdvanceDelayHours;

    /** 阈值首次达标时间（服务端写入，用于延迟判定） */
    private java.util.Date autoAdvanceReadyTime;

    /**
     * 课程级物联网实验开关：1=开启。
     * 开启后教师首页课程卡片与学生首页才显示物联入口；实验与分组仍在物联页配置。
     */
    private Boolean iotEnabled;

    /** 本课对应教材册ID；为空表示老师未指定教材课次。 */
    private Long textbookBookId;

    /** 本课对应教材课次稳定键，如 lesson-6；为空表示未绑定。 */
    private String textbookSectionKey;

    /** 课程包含的题目列表 (非数据库字段) */
    private List<BizLessonQuestion> questions;

    // --- Getter and Setter methods ---

    public Long getLessonId() {
        return lessonId;
    }

    public void setLessonId(Long lessonId) {
        this.lessonId = lessonId;
    }

    public String getLessonTitle() {
        return lessonTitle;
    }

    public void setLessonTitle(String lessonTitle) {
        this.lessonTitle = lessonTitle;
    }

    public Long getGrade() {
        return grade;
    }

    public void setGrade(Long grade) {
        this.grade = grade;
    }

    public String getEntryYear() {
        return entryYear;
    }

    public void setEntryYear(String entryYear) {
        this.entryYear = entryYear;
    }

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

    public Long getCreatorId() {
        return creatorId;
    }

    public void setCreatorId(Long creatorId) {
        this.creatorId = creatorId;
    }

    public Long getDeptId() {
        return deptId;
    }

    public void setDeptId(Long deptId) {
        this.deptId = deptId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getShuffleMode() {
        return shuffleMode;
    }

    public void setShuffleMode(Integer shuffleMode) {
        this.shuffleMode = shuffleMode;
    }

    public Integer getRandomChoiceCount() {
        return randomChoiceCount;
    }

    public void setRandomChoiceCount(Integer randomChoiceCount) {
        this.randomChoiceCount = randomChoiceCount;
    }

    public Integer getRandomJudgmentCount() {
        return randomJudgmentCount;
    }

    public void setRandomJudgmentCount(Integer randomJudgmentCount) {
        this.randomJudgmentCount = randomJudgmentCount;
    }

    public Integer getRandomContextCount() {
        return randomContextCount;
    }

    public void setRandomContextCount(Integer randomContextCount) {
        this.randomContextCount = randomContextCount;
    }

    public String getLessonMode() {
        return lessonMode;
    }

    public void setLessonMode(String lessonMode) {
        this.lessonMode = lessonMode;
    }

    public String getTeacherNote() {
        return teacherNote;
    }

    public void setTeacherNote(String teacherNote) {
        this.teacherNote = teacherNote;
    }

    public Boolean getAutoAdvanceEnabled() {
        return autoAdvanceEnabled;
    }

    public void setAutoAdvanceEnabled(Boolean autoAdvanceEnabled) {
        this.autoAdvanceEnabled = autoAdvanceEnabled;
    }

    public Integer getAutoAdvanceThresholdPct() {
        return autoAdvanceThresholdPct;
    }

    public void setAutoAdvanceThresholdPct(Integer autoAdvanceThresholdPct) {
        this.autoAdvanceThresholdPct = autoAdvanceThresholdPct;
    }

    public java.math.BigDecimal getAutoAdvanceDelayHours() {
        return autoAdvanceDelayHours;
    }

    public void setAutoAdvanceDelayHours(java.math.BigDecimal autoAdvanceDelayHours) {
        this.autoAdvanceDelayHours = autoAdvanceDelayHours;
    }

    public java.util.Date getAutoAdvanceReadyTime() {
        return autoAdvanceReadyTime;
    }

    public void setAutoAdvanceReadyTime(java.util.Date autoAdvanceReadyTime) {
        this.autoAdvanceReadyTime = autoAdvanceReadyTime;
    }

    public Boolean getIotEnabled() {
        return iotEnabled;
    }

    public void setIotEnabled(Boolean iotEnabled) {
        this.iotEnabled = iotEnabled;
    }

    public Long getTextbookBookId() {
        return textbookBookId;
    }

    public void setTextbookBookId(Long textbookBookId) {
        this.textbookBookId = textbookBookId;
    }

    public String getTextbookSectionKey() {
        return textbookSectionKey;
    }

    public void setTextbookSectionKey(String textbookSectionKey) {
        this.textbookSectionKey = textbookSectionKey;
    }

    public List<BizLessonQuestion> getQuestions()
    {
        return questions;
    }

    public void setQuestions(List<BizLessonQuestion> questions)
    {
        this.questions = questions;
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
                .append("lessonId", getLessonId())
                .append("lessonTitle", getLessonTitle())
                .append("grade", getGrade())
                .append("entryYear", getEntryYear())
                .append("status", getStatus())
                .append("semester", getSemester())
                .append("lessonNum", getLessonNum())
                .append("textbookBookId", getTextbookBookId())
                .append("textbookSectionKey", getTextbookSectionKey())
                .append("lessonMode", getLessonMode())
                .append("teacherNote", getTeacherNote())
                .append("creatorId", getCreatorId())
                .append("createBy", getCreateBy())
                .append("createTime", getCreateTime())
                .append("updateBy", getUpdateBy())
                .append("updateTime", getUpdateTime())
                .append("questions", getQuestions()) // 补充 questions
                .toString();
    }
}
