import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import {
  isSeatGuardExemptPath,
  isStudentSubRouteBlocked,
  seatAssociationSignature,
  formatSeatDisplay
} from '../studentSeatGuard.js'

const __dirname = path.dirname(fileURLToPath(import.meta.url))

test('机位锁定豁免路径仅放行学生首页、区域抽测及非学生路径', () => {
  assert.equal(isSeatGuardExemptPath('/student/index'), true)
  assert.equal(isSeatGuardExemptPath('/student/county-exam'), true)
  assert.equal(isSeatGuardExemptPath('/student/county-exam/paper'), true)
  assert.equal(isSeatGuardExemptPath('/login'), true)
  assert.equal(isSeatGuardExemptPath('/student/python-practice'), false)
  assert.equal(isSeatGuardExemptPath('/student/extension'), false)
  assert.equal(isSeatGuardExemptPath('/student/iot'), false)
  assert.equal(isSeatGuardExemptPath('/student/guide-sheet'), false)
  assert.equal(isSeatGuardExemptPath('/student/collaboration/12'), false)
  assert.equal(isSeatGuardExemptPath('/student/textbook/read/5'), false)
})

test('子路由防绕过仅针对当前已锁定学生账号生效，不误伤其他账号或教师', () => {
  const lockedState = { blocked: true, checkedAccount: 101 }
  assert.equal(isStudentSubRouteBlocked('/student/python-practice', ['student'], lockedState, 101), true)
  assert.equal(isStudentSubRouteBlocked('/student/extension', ['student'], lockedState, 101), true)
  assert.equal(isStudentSubRouteBlocked('/student/county-exam', ['student'], lockedState, 101), false)
  assert.equal(isStudentSubRouteBlocked('/student/index', ['student'], lockedState, 101), false)
  assert.equal(isStudentSubRouteBlocked('/student/python-practice', ['student'], lockedState, 202), false)
  assert.equal(isStudentSubRouteBlocked('/student/python-practice', ['teacher'], lockedState, 101), false)
  assert.equal(isStudentSubRouteBlocked('/student/python-practice', ['student'], { blocked: false, checkedAccount: 101 }, 101), false)
})

test('机位签名与展示文案能区分未关联、自动编号与真实机位号', () => {
  assert.equal(seatAssociationSignature(null), '')
  assert.equal(seatAssociationSignature({ associated: false, seatName: '06机' }), '')
  assert.equal(
    seatAssociationSignature({ associated: true, roomName: '2', seatName: '06机', localIp: '192.168.17.4' }),
    '2|06机|192.168.17.4'
  )
  assert.equal(formatSeatDisplay('2', '06机', '尚未关联机位助手'), '2 · 06机')
  assert.equal(formatSeatDisplay('未分配机房', '03机', '教师尚未确认你的机位'), '03机')
  assert.equal(formatSeatDisplay('未分配机房', '电脑-d8c78b7a26e4', '尚未关联机位助手'), '电脑-d8c78b7a26e4')
  assert.equal(formatSeatDisplay('', '', '尚未关联机位助手'), '尚未关联机位助手')
})

test('学生首页在机位锁定时收口顶部导航与改密入口，且请求返回前不闪烁解锁', () => {
  const indexPath = path.resolve(__dirname, '../../views/student/index.vue')
  const source = fs.readFileSync(indexPath, 'utf8')
  assert.ok(source.includes('<StudentSpaceSwitch v-if="showHeaderNav"'))
  assert.ok(source.includes('<template v-if="showHeaderNav">'))
  assert.ok(source.includes('v-if="!showHeaderNav" class="locked-user-bar"'))
  assert.ok(source.includes('v-if="!userStore.passwordChangeLocked && !seatGuardBlocked" command="password"'))
  assert.ok(source.includes('watch(currentSeatSignature'))
  const fetchMatch = source.match(/async function fetchData\(opts = \{\}\) \{[\s\S]*?try \{/)
  assert.ok(fetchMatch && !fetchMatch[0].includes('seatGuardBlocked.value = false'))
})
