// 统一处理含共用情境的选择题分组排序、随机抽取与学生端卡片聚合

export function seededShuffle(array, seed) {
  const result = [...array]
  const m = 2147483647
  const a = 16807
  let s = Math.abs(Math.trunc(seed)) % m
  if (s === 0) s = 1

  for (let i = result.length - 1; i > 0; i--) {
    s = (s * a) % m
    const j = s % (i + 1)
    ;[result[i], result[j]] = [result[j], result[i]]
  }
  return result
}

export function splitChoiceQuestions(choices) {
  const standalone = []
  const groupMap = new Map()
  for (const q of choices || []) {
    if (!q) continue
    if (q.contextId == null) {
      standalone.push(q)
    } else {
      const key = String(q.contextId)
      if (!groupMap.has(key)) groupMap.set(key, [])
      groupMap.get(key).push(q)
    }
  }
  const contextGroups = []
  for (const group of groupMap.values()) {
    group.sort((a, b) => {
      const oa = a.contextOrder ?? Number.MAX_SAFE_INTEGER
      const ob = b.contextOrder ?? Number.MAX_SAFE_INTEGER
      if (oa !== ob) return oa - ob
      const na = a.orderNum ?? Number.MAX_SAFE_INTEGER
      const nb = b.orderNum ?? Number.MAX_SAFE_INTEGER
      if (na !== nb) return na - nb
      return (a.questionId ?? 0) - (b.questionId ?? 0)
    })
    contextGroups.push(group)
  }
  return { standalone, contextGroups }
}

/**
 * 普通课学生端：按出题模式对选择题、判断题进行确定性分组排序与抽取。
 * 同一 contextId 的选择题始终作为整体块，内部保持原顺序。
 */
export function applyGroupedRandomShuffle(questions, config, studentId, lessonIdVal) {
  const { shuffleMode = 0, randomChoiceCount = 0, randomJudgmentCount = 0, randomContextCount = 0 } = config || {}
  const list = Array.isArray(questions) ? questions : []
  if (shuffleMode === 0) {
    // 固定顺序时也把同情境的题目归拢到首次出现位置，防止中间被普通单题插队
    const typing = list.filter(q => q.questionType === 'typing')
    const practical = list.filter(q => q.questionType === 'practical')
    const rawChoices = list.filter(q => q.questionType === 'choice')
    const judgment = list.filter(q => q.questionType === 'judgment')
    const { contextGroups } = splitChoiceQuestions(rawChoices)
    const groupById = new Map(contextGroups.map(g => [String(g[0].contextId), g]))
    const emitted = new Set()
    const orderedChoices = []
    for (const q of rawChoices) {
      if (q.contextId == null) {
        orderedChoices.push(q)
      } else {
        const key = String(q.contextId)
        if (!emitted.has(key)) {
          emitted.add(key)
          orderedChoices.push(...(groupById.get(key) || []))
        }
      }
    }
    return [...typing, ...practical, ...orderedChoices, ...judgment]
  }

  const seed = (studentId || 0) * 10000 + (lessonIdVal || 0)
  const typing = list.filter(q => q.questionType === 'typing')
  const practical = list.filter(q => q.questionType === 'practical')
  const rawChoices = list.filter(q => q.questionType === 'choice')
  let judgment = list.filter(q => q.questionType === 'judgment')

  const { standalone, contextGroups } = splitChoiceQuestions(rawChoices)
  let pickedStandalone = seededShuffle(standalone, seed)
  let pickedGroups = seededShuffle(contextGroups, seed + 17)

  if (shuffleMode === 2) {
    if (randomChoiceCount > 0 && randomChoiceCount < pickedStandalone.length) {
      pickedStandalone = pickedStandalone.slice(0, randomChoiceCount)
    }
    if (randomContextCount > 0 && randomContextCount < pickedGroups.length) {
      pickedGroups = pickedGroups.slice(0, randomContextCount)
    }
    if (randomJudgmentCount > 0 && randomJudgmentCount < judgment.length) {
      judgment = seededShuffle(judgment, seed + 1).slice(0, randomJudgmentCount)
    } else {
      judgment = seededShuffle(judgment, seed + 1)
    }
  } else {
    judgment = seededShuffle(judgment, seed + 1)
  }

  const blocks = [
    ...pickedStandalone.map(q => [q]),
    ...pickedGroups
  ]
  const shuffledBlocks = seededShuffle(blocks, shuffleMode === 2 ? seed + 31 : seed)
  const choice = shuffledBlocks.flat()
  return [...typing, ...practical, ...choice, ...judgment]
}

/**
 * 将已排序的理论题列表聚合成渲染块：普通题为单题块，同 contextId 相邻小题聚合成情境块。
 */
export function groupTheoryQuestionsForDisplay(theoryQuestions) {
  const blocks = []
  let globalIndex = 0
  for (const q of theoryQuestions || []) {
    const idx = globalIndex++
    if (q.contextId != null && (q.contextContent || (q.contextMedia?.stem && q.contextMedia.stem.length))) {
      const last = blocks[blocks.length - 1]
      if (last && last.isContext && String(last.contextId) === String(q.contextId)) {
        last.items.push({ question: q, index: idx })
      } else {
        blocks.push({
          key: `ctx-${q.contextId}-${idx}`,
          isContext: true,
          contextId: q.contextId,
          contextTitle: q.contextTitle || '',
          contextContent: q.contextContent || '',
          contextMedia: q.contextMedia || { schemaVersion: 1, stem: [], options: { A: [], B: [], C: [], D: [] } },
          items: [{ question: q, index: idx }]
        })
      }
    } else {
      blocks.push({
        key: `q-${q.questionId}-${idx}`,
        isContext: false,
        question: q,
        index: idx
      })
    }
  }
  return blocks
}

export function calculateChoicePoolStats(choices) {
  const { standalone, contextGroups } = splitChoiceQuestions(choices)
  const contextQuestionCount = contextGroups.reduce((sum, g) => sum + g.length, 0)
  return {
    standaloneCount: standalone.length,
    contextGroupCount: contextGroups.length,
    contextQuestionCount,
    standalone,
    contextGroups,
  }
}

export function calculateChoiceEffectiveScore(choices, shuffleMode, randomChoiceCount, randomContextCount) {
  const { standalone, contextGroups } = splitChoiceQuestions(choices)
  const sumList = (arr) => arr.reduce((s, q) => s + Number(q.questionScore || 0), 0)
  if (shuffleMode !== 2) {
    return sumList(standalone) + contextGroups.reduce((s, g) => s + sumList(g), 0)
  }
  let score = 0
  if (randomChoiceCount > 0 && randomChoiceCount < standalone.length) {
    score += standalone.slice(0, randomChoiceCount).reduce((s, q) => s + Number(q.questionScore || 0), 0)
  } else {
    score += sumList(standalone)
  }
  if (randomContextCount > 0 && randomContextCount < contextGroups.length) {
    score += contextGroups.slice(0, randomContextCount).reduce((s, g) => s + sumList(g), 0)
  } else {
    score += contextGroups.reduce((s, g) => s + sumList(g), 0)
  }
  return score
}

export function hasInconsistentChoiceScores(choices, shuffleMode, randomChoiceCount, randomContextCount) {
  if (shuffleMode !== 2) return false
  const { standalone, contextGroups } = splitChoiceQuestions(choices)
  if (randomChoiceCount > 0 && randomChoiceCount < standalone.length) {
    const first = Number(standalone[0]?.questionScore || 0)
    if (standalone.some(q => Number(q.questionScore || 0) !== first)) return true
  }
  if (randomContextCount > 0 && randomContextCount < contextGroups.length) {
    const groupSum = (g) => g.reduce((s, q) => s + Number(q.questionScore || 0), 0)
    const firstGroup = groupSum(contextGroups[0])
    if (contextGroups.some(g => groupSum(g) !== firstGroup)) return true
  }
  return false
}
