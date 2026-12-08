import test from 'node:test'
import assert from 'node:assert/strict'

import {
  draftMatchesActiveSheet,
  stripDraftSheetIdentity
} from '../utils/draftRecovery.js'

test('新建页恢复旧草稿时丢弃旧模板身份', () => {
  const draft = {
    draftKey: 'user-1911-new-mtux2o4a-bqy212',
    sheetId: 19,
    content: JSON.stringify({
      metadata: {
        sheetId: 19,
        sheetTitle: '用人工智能解决“韩信点兵”问题',
        grade: 6,
        lessonNum: 12
      }
    })
  }

  assert.equal(draftMatchesActiveSheet(draft, null), true)
  assert.deepEqual(stripDraftSheetIdentity(draft.content && JSON.parse(draft.content).metadata), {
    sheetTitle: '用人工智能解决“韩信点兵”问题',
    grade: 6,
    lessonNum: 12
  })
})

test('已有模板只恢复同一模板的草稿', () => {
  assert.equal(draftMatchesActiveSheet({ sheetId: 19 }, 19), true)
  assert.equal(draftMatchesActiveSheet({ sheetId: 18 }, 19), false)
  assert.equal(draftMatchesActiveSheet({ sheetId: null }, 19), true)
})

test('按自动保存草稿记录的真实结构判断归属', () => {
  const draftRecord = {
    draftKey: 'user-1911-sheet-19',
    sheetId: 18,
    revision: 3,
    content: JSON.stringify({
      metadata: { sheetTitle: '另一份模板' },
      formJson: { widgetList: [] }
    })
  }
  assert.equal(draftMatchesActiveSheet(draftRecord, 19), false)
  assert.equal(draftMatchesActiveSheet({ ...draftRecord, sheetId: 19 }, 19), true)
  assert.equal(draftMatchesActiveSheet({ ...draftRecord, sheetId: null }, 19), true)
})

test('保存草稿时移除版本字段，避免把旧版本号带入下一次编辑', () => {
  assert.deepEqual(stripDraftSheetIdentity({
    sheetId: 19,
    versionNo: 5,
    sheetTitle: '韩信点兵',
    estimatedMinutes: 40
  }), {
    sheetTitle: '韩信点兵',
    estimatedMinutes: 40
  })
})
