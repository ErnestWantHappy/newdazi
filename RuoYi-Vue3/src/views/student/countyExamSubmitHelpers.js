export const COUNTY_EXAM_ALLOWED_UPLOAD_EXTENSIONS = [
  'doc', 'docx', 'ppt', 'pptx', 'xls', 'xlsx', 'pdf', 'jpg', 'jpeg', 'png', 'html', 'htm'
];

export function validateCountyExamUploadFile(fileName) {
  const name = String(fileName || '').trim();
  const dotIndex = name.lastIndexOf('.');
  const ext = dotIndex >= 0 ? name.slice(dotIndex + 1).toLowerCase() : '';
  if (COUNTY_EXAM_ALLOWED_UPLOAD_EXTENSIONS.includes(ext)) {
    return { valid: true, message: '' };
  }
  if (ext === 'url' || ext === 'lnk') {
    return {
      valid: false,
      message: '不能上传快捷方式（.url），请上传真实作品文件（如 .html）'
    };
  }
  if (ext === 'txt' || !ext) {
    return {
      valid: false,
      message: '不能上传 .txt 或无扩展名文件，网页作品请另存为 .html 后再上传'
    };
  }
  return {
    valid: false,
    message: '暂不支持该文件格式，请上传 doc/docx/ppt/pptx/xls/xlsx/pdf/jpg/png/html/htm 文件'
  };
}

export function isCountyExamClosedMessage(message) {
  const text = String(message || '');
  return ['已关闭', '未开启', '已结束', '已最终提交', '自动交卷'].some(token => text.includes(token));
}
