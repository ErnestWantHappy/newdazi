import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const root = path.resolve(__dirname, '../../../..')

test('打字实时榜接口关闭防重提交与全局弹窗，避免快速重打时误拦截', () => {
  const api = fs.readFileSync(path.join(root, 'src/api/business/typingRank.js'), 'utf8')
  assert.match(api, /startTypingRank[\s\S]*repeatSubmit:\s*false/)
  assert.match(api, /reportTypingRank[\s\S]*repeatSubmit:\s*false/)
  assert.match(api, /getTypingRankSnapshot[\s\S]*silentError:\s*true/)
})

test('打字争霸榜组件保持交卷自动收起，并在就绪与刷新令牌变化时立即拉取最新榜单', () => {
  const board = fs.readFileSync(path.join(root, 'src/components/TypingRankBoard/index.vue'), 'utf8')
  assert.ok(board.includes('reportReady'))
  assert.ok(board.includes('refreshToken'))
  assert.ok(board.includes('collapsed.value = !running'))
  assert.ok(board.includes('props.running && props.reportReady && Boolean(props.answer)'))
  assert.ok(board.includes('pendingRefresh = true'))
  assert.ok(board.includes('seq === requestSeq'))
})

test('学生首页每道打字题随课程开关挂载实时榜，重打失败不卸载榜单', () => {
  const index = fs.readFileSync(path.join(root, 'src/views/student/index.vue'), 'utf8')
  assert.match(index, /<typing-rank-board\s+v-if="typingRankEnabled"/)
  assert.ok(!index.includes('typingRankQuestionId'))
  assert.ok(index.includes('typingRankEnabled.value = res.typingRankEnabled !== false'))
  const startBlock = index.slice(index.indexOf('function startTypingPractice'), index.indexOf('function restartTyping'))
  const catchBlock = startBlock.slice(startBlock.indexOf('.catch('))
  assert.ok(!catchBlock.includes('typingRankEnabled.value = false'))
})
