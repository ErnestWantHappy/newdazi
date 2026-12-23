const PREFIX = 'typing:draft:v1:'
export const MAX_DRAFT_AGE_MS = 24 * 60 * 60 * 1000
const MAX_FUTURE_SKEW_MS = 5 * 60 * 1000
export const SINGLE_RESTORE_GRACE_SEC = 45
export const MAX_RESTORE_COUNT = 2
export const MAX_TOTAL_GRACE_SEC = 90

function defaultStorage() {
  try {
    return typeof localStorage !== 'undefined' ? localStorage : null
  } catch (_) {
    return null
  }
}

export function typingDraftKey(ownerUserId, lessonId, questionId) {
  if (
    ownerUserId == null || ownerUserId === '' ||
    lessonId == null || lessonId === '' ||
    questionId == null || questionId === ''
  ) {
    return ''
  }
  return `${PREFIX}${String(ownerUserId)}:${String(lessonId)}:${String(questionId)}`
}

export function parseServerSubmitTimeMs(submitted) {
  const raw = submitted?.submitTime
  if (!raw) return 0
  if (typeof raw === 'number') return Number.isFinite(raw) ? raw : 0
  const parsed = Date.parse(String(raw).replace(' ', 'T'))
  return Number.isFinite(parsed) ? parsed : 0
}

export function saveTypingLocalDraft(payload, storage = defaultStorage()) {
  const key = typingDraftKey(payload?.ownerUserId, payload?.lessonId, payload?.questionId)
  if (!key || !storage) return false
  const now = Number.isFinite(payload?.savedAt) ? Number(payload.savedAt) : Date.now()
  const durationLimit = Math.max(1, Number(payload?.durationLimit) || 600)
  let elapsedSeconds = Math.min(durationLimit, Math.max(0, Math.floor(Number(payload?.elapsedSeconds) || 0)))
  let restoreCount = Math.max(0, Math.floor(Number(payload?.restoreCount) || 0))
  let totalGraceSeconds = Math.max(0, Math.floor(Number(payload?.totalGraceSeconds) || 0))

  if (payload?.allowElapsedReset !== true) {
    try {
      const existing = JSON.parse(storage.getItem(key) || 'null')
      if (
        existing &&
        existing.version === 1 &&
        String(existing.ownerUserId) === String(payload.ownerUserId) &&
        Number(existing.typingRevision || 0) === Number(payload.typingRevision || 0) &&
        Boolean(existing.isRetry) === Boolean(payload.isRetry)
      ) {
        elapsedSeconds = Math.min(durationLimit, Math.max(elapsedSeconds, Math.floor(Number(existing.elapsedSeconds) || 0)))
        restoreCount = Math.max(restoreCount, Math.floor(Number(existing.restoreCount) || 0))
        totalGraceSeconds = Math.max(totalGraceSeconds, Math.floor(Number(existing.totalGraceSeconds) || 0))
      }
    } catch (_) {
      // 旧草稿损坏时按新草稿覆写，不阻断答题保存。
    }
  }

  const record = {
    version: 1,
    ownerUserId: String(payload.ownerUserId),
    lessonId: Number(payload.lessonId),
    questionId: Number(payload.questionId),
    typingRevision: Number(payload.typingRevision || 0),
    text: String(payload?.text || ''),
    elapsedSeconds,
    durationLimit,
    pendingSubmit: Boolean(payload?.pendingSubmit),
    isRetry: Boolean(payload?.isRetry),
    baselineServerSubmitTimeMs: Math.max(0, Number(payload?.baselineServerSubmitTimeMs) || 0),
    restoreCount,
    totalGraceSeconds,
    savedAt: now
  }

  try {
    storage.setItem(key, JSON.stringify(record))
    return true
  } catch (_) {
    // 机房浏览器存储异常或满配额时静默降级，不中断答题或交卷。
    return false
  }
}

export function loadTypingLocalDraft(
  { ownerUserId, lessonId, questionId, typingRevision = 0, now = Date.now() },
  storage = defaultStorage()
) {
  const key = typingDraftKey(ownerUserId, lessonId, questionId)
  if (!key || !storage) return null
  try {
    const raw = storage.getItem(key)
    if (!raw) return null
    const draft = JSON.parse(raw)
    if (
      !draft ||
      draft.version !== 1 ||
      String(draft.ownerUserId) !== String(ownerUserId) ||
      String(draft.lessonId) !== String(lessonId) ||
      String(draft.questionId) !== String(questionId)
    ) {
      return null
    }
    if (
      Number(draft.typingRevision || 0) !== Number(typingRevision || 0) ||
      !Number.isFinite(Number(draft.savedAt)) ||
      now - Number(draft.savedAt) > MAX_DRAFT_AGE_MS ||
      Number(draft.savedAt) - now > MAX_FUTURE_SKEW_MS
    ) {
      storage.removeItem(key)
      return null
    }
    return draft
  } catch (_) {
    try { storage.removeItem(key) } catch (_) {}
    return null
  }
}

export function clearTypingLocalDraft(ownerUserId, lessonId, questionId, storage = defaultStorage()) {
  const key = typingDraftKey(ownerUserId, lessonId, questionId)
  if (!key || !storage) return
  try {
    storage.removeItem(key)
  } catch (_) {
    // 清理异常不影响页面流程。
  }
}

/**
 * 结合服务端提交状态与防刷分规则决定草稿去留：
 * 1) 服务端已提交且非重打，或服务端存在更新提交时，一律清理本地草稿；
 * 2) 交卷/到时撞上掉线产生的草稿，恢复为只读待补交态，禁止继续改字或重计时；
 * 3) 打字中途掉线恢复时计时严格单调递增，单次/累计离线宽限均封顶，防止反复刷新刷高速度。
 */
export function resolveTypingDraftRestore({
  draft,
  hasSubmitted,
  serverSubmitTimeMs = 0,
  durationLimit,
  now = Date.now()
}) {
  if (!draft) return { action: 'none' }
  const limit = Math.max(1, Number(durationLimit) || Number(draft.durationLimit) || 600)

  if (hasSubmitted) {
    if (!draft.isRetry) {
      return { action: 'clear' }
    }
    const baseline = Number(draft.baselineServerSubmitTimeMs || 0)
    if (baseline > 0 && Number(serverSubmitTimeMs || 0) > baseline) {
      return { action: 'clear' }
    }
  }

  const text = String(draft.text || '')
  if (!text && !draft.pendingSubmit) {
    return { action: 'clear' }
  }

  const baseElapsed = Math.min(limit, Math.max(0, Math.floor(Number(draft.elapsedSeconds) || 0)))

  if (draft.pendingSubmit) {
    const frozenElapsed = Math.min(limit, Math.max(1, baseElapsed))
    return {
      action: 'restore_pending_submit',
      text,
      elapsedSeconds: frozenElapsed,
      timeLeft: Math.max(0, limit - frozenElapsed),
      isRetry: Boolean(draft.isRetry),
      baselineServerSubmitTimeMs: Number(draft.baselineServerSubmitTimeMs || 0),
      restoreCount: Number(draft.restoreCount || 0),
      totalGraceSeconds: Number(draft.totalGraceSeconds || 0)
    }
  }

  const restoreCount = Math.max(0, Math.floor(Number(draft.restoreCount) || 0))
  const totalGraceSeconds = Math.max(0, Math.floor(Number(draft.totalGraceSeconds) || 0))
  const offlineSeconds = Math.max(0, Math.floor((now - Number(draft.savedAt || now)) / 1000))
  const canGrantGrace = restoreCount < MAX_RESTORE_COUNT && totalGraceSeconds < MAX_TOTAL_GRACE_SEC
  const allowedGrace = canGrantGrace
    ? Math.min(SINGLE_RESTORE_GRACE_SEC, MAX_TOTAL_GRACE_SEC - totalGraceSeconds, offlineSeconds)
    : 0

  const nextElapsed = Math.min(
    limit,
    Math.max(baseElapsed, baseElapsed + Math.max(0, offlineSeconds - allowedGrace))
  )
  const nextTimeLeft = Math.max(0, limit - nextElapsed)
  const nextRestoreCount = restoreCount + (allowedGrace > 0 ? 1 : 0)
  const nextTotalGrace = totalGraceSeconds + allowedGrace

  if (nextTimeLeft <= 0) {
    return {
      action: 'restore_pending_submit',
      text,
      elapsedSeconds: limit,
      timeLeft: 0,
      isRetry: Boolean(draft.isRetry),
      baselineServerSubmitTimeMs: Number(draft.baselineServerSubmitTimeMs || 0),
      restoreCount: nextRestoreCount,
      totalGraceSeconds: nextTotalGrace
    }
  }

  return {
    action: 'restore_active',
    text,
    elapsedSeconds: nextElapsed,
    timeLeft: nextTimeLeft,
    isRetry: Boolean(draft.isRetry),
    baselineServerSubmitTimeMs: Number(draft.baselineServerSubmitTimeMs || 0),
    restoreCount: nextRestoreCount,
    totalGraceSeconds: nextTotalGrace
  }
}
