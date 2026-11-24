-- 130：四年级 1 班《数据解读与分析》，两份当前 Excel 作品的旧预览。
-- 先校验当前版本及旧 PDF 备份。仅标记这两份派生预览重算。
START TRANSACTION;
UPDATE biz_practical_attachment AS att
JOIN biz_student_answer AS a ON a.practical_version_id = att.version_id
JOIN biz_practical_submission_version AS v ON v.version_id = att.version_id
JOIN biz_student AS s ON s.student_id = a.student_id
SET att.normalized_status = 'failed',
    att.preview_status = 'pending',
    att.normalized_error_message = 'Excel 页宽预览定向重算 20261123',
    att.normalized_last_retry_time = NOW(),
    att.update_time = NOW()
WHERE (att.attachment_id, a.answer_id) IN ((83232, 915870), (83250, 915908))
  AND att.file_order = 0
  AND att.file_kind = 'OFFICE' AND att.file_extension = 'xlsx'
  AND att.preview_status = 'success' AND att.normalized_status = 'success'
  AND att.renderer_version = 'page-jpeg-v4' AND v.version_status = 'CURRENT'
  AND JSON_LENGTH(att.normalized_pages_json) = 2
  AND a.lesson_id = 990949 AND a.question_id = 991698
  AND s.entry_year = '2023' AND s.class_code = '1';
SELECT ROW_COUNT();
COMMIT;
