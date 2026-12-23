package com.ruoyi.business.domain;

import java.util.Date;

/**
 * 班级锁定的课程题目快照。
 *
 * 课程模板可以继续供未开始班级使用，已经产生作答的班级则固定读取这里的关系。
 */
public class BizLessonClassQuestion
{
    private Long id;
    private Long lessonId;
    private Long deptId;
    private String entryYear;
    private String classCode;
    private Long questionId;
    private Long questionScore;
    private Long orderNum;
    private Integer typingDurationOverride;
    private Date lockedAt;
    private String source;
    private String createBy;
    private Date createTime;
    private Date updateTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getLessonId() { return lessonId; }
    public void setLessonId(Long lessonId) { this.lessonId = lessonId; }

    public Long getDeptId() { return deptId; }
    public void setDeptId(Long deptId) { this.deptId = deptId; }

    public String getEntryYear() { return entryYear; }
    public void setEntryYear(String entryYear) { this.entryYear = entryYear; }

    public String getClassCode() { return classCode; }
    public void setClassCode(String classCode) { this.classCode = classCode; }

    public Long getQuestionId() { return questionId; }
    public void setQuestionId(Long questionId) { this.questionId = questionId; }

    public Long getQuestionScore() { return questionScore; }
    public void setQuestionScore(Long questionScore) { this.questionScore = questionScore; }

    public Long getOrderNum() { return orderNum; }
    public void setOrderNum(Long orderNum) { this.orderNum = orderNum; }

    public Integer getTypingDurationOverride() { return typingDurationOverride; }
    public void setTypingDurationOverride(Integer typingDurationOverride) { this.typingDurationOverride = typingDurationOverride; }

    public Date getLockedAt() { return lockedAt; }
    public void setLockedAt(Date lockedAt) { this.lockedAt = lockedAt; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public String getCreateBy() { return createBy; }
    public void setCreateBy(String createBy) { this.createBy = createBy; }

    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }

    public Date getUpdateTime() { return updateTime; }
    public void setUpdateTime(Date updateTime) { this.updateTime = updateTime; }
}
