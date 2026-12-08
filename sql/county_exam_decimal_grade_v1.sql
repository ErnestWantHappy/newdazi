-- 区域抽测评分保留一位小数，兼容历史整数成绩。
ALTER TABLE biz_county_exam_answer MODIFY COLUMN score DECIMAL(11,1) NULL DEFAULT 0 COMMENT '得分';
ALTER TABLE biz_county_exam_grading_detail MODIFY COLUMN score DECIMAL(11,1) NULL DEFAULT 0 COMMENT '得分';
