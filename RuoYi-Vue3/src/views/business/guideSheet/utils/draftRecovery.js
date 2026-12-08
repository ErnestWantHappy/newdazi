/**
 * 草稿只用于恢复编辑内容，不能让旧草稿里的模板 ID 改写当前页面身份。
 */
export function stripDraftSheetIdentity(metadata) {
  if (!metadata || typeof metadata !== 'object') return {}
  const { sheetId, versionNo, ...editableMetadata } = metadata
  return editableMetadata
}

/**
 * 已有模板只能恢复同一模板的草稿；新建页允许恢复旧草稿内容，但会丢弃旧模板 ID。
 */
export function draftMatchesActiveSheet(draft, activeSheetId) {
  if (activeSheetId == null || activeSheetId === '') return true
  // 自动保存回传的是草稿记录（sheetId 在顶层），恢复内容里则可能带 metadata.sheetId。
  const draftSheetId = draft?.sheetId ?? draft?.metadata?.sheetId ?? draft?.content?.metadata?.sheetId
  if (draftSheetId == null || draftSheetId === '') return true
  return String(draftSheetId) === String(activeSheetId)
}
