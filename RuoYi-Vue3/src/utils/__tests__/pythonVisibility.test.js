import test from 'node:test'
import assert from 'node:assert/strict'
import { canManagePythonQuestion, canReadPythonReferenceAnswer, existingPythonVisibility, pythonImportPayload, pythonVisibilitySummary } from '../pythonVisibility.js'
import { read } from './helpers/workbenchSource.js'

test('新题默认公开，旧私有题和旧空值编辑时不自动公开', () => {
  const page = read('src/views/business/question/index.vue')
  assert.match(page, /isPublic: "Y"/)
  assert.doesNotMatch(page, /form\.value\.isPublic\s*=\s*["']Y["']/)
  for (const value of ['N', '0', null, undefined]) assert.equal(existingPythonVisibility(value), 'N')
  for (const value of ['Y', '1']) assert.equal(existingPythonVisibility(value), 'Y')
})

test('整批设置不污染原表格和测试点，按表格可还原', () => {
  const sheet = {questions: [{isPublic:'否'}, {isPublic:''}], testCases:[{isPublic:'0'}]}
  for (const mode of ['Y','N']) {
    const payload = pythonImportPayload(sheet, mode)
    assert.deepEqual(payload.questions.map(q => q.isPublic), [mode, mode])
    assert.deepEqual(payload.testCases, [{isPublic:'0'}])
  }
  assert.deepEqual(pythonImportPayload(sheet,'sheet').questions, [{isPublic:'否'}, {isPublic:''}])
  assert.throws(() => pythonImportPayload(sheet,'未知'))
  assert.equal(pythonVisibilitySummary([{isPublic:'Y'},{isPublic:'N'}]), '公开 1 道，私有 1 道')
})

test('所有教师和教研员可看 Python 参考答案，隐藏测试点仍只给创建者或管理员', () => {
  const ownQuestion = { creatorId: 100 }
  const otherQuestion = { creatorId: 200 }
  assert.equal(canReadPythonReferenceAnswer(ownQuestion, 100, ['teacher'], ['business:question:edit']), true)
  assert.equal(canReadPythonReferenceAnswer(otherQuestion, 100, ['teacher'], ['business:question:query']), true)
  assert.equal(canReadPythonReferenceAnswer(otherQuestion, 100, ['researcher'], ['business:question:query']), true)
  assert.equal(canReadPythonReferenceAnswer(otherQuestion, 100, ['admin'], ['*:*:*']), true)
  assert.equal(canReadPythonReferenceAnswer(otherQuestion, 100, ['student'], []), false)
  assert.equal(canManagePythonQuestion(otherQuestion, 100, ['teacher'], ['business:question:edit']), false)
  assert.equal(canManagePythonQuestion(ownQuestion, 100, ['teacher'], ['business:question:edit']), true)
})
