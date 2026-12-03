import test from 'node:test'
import assert from 'node:assert/strict'
import {
  studentNumberText,
  studentMachineLabel,
  studentIpText,
  studentMetaItems
} from '../studentIdentity.js'

test('学号优先显示，空学号不伪装成机位号', () => {
  assert.equal(studentNumberText({ studentNo: ' 01 ' }), '01')
  assert.equal(studentNumberText({ studentNo: '' }), '学号未登记')
  assert.equal(studentNumberText({}), '学号未登记')
})

test('机位名和 IP 只作为第二行辅助信息', () => {
  const student = { studentNo: '01', studentName: '张三' }
  const observation = { seatName: 'A03', localIp: '10.52.1.23' }
  assert.equal(studentMachineLabel(observation), 'A03')
  assert.equal(studentIpText(student, observation), '内网 IP：10.52.1.23')
  assert.deepEqual(studentMetaItems(student, observation), ['A03', '内网 IP：10.52.1.23'])
  assert.deepEqual(studentMetaItems(student, {}), [])
})

test('自动指纹机位名不显示，常用机位可回退展示', () => {
  assert.equal(studentMachineLabel({ seatName: '电脑-d8c78b7a26e4', expectedSeat: 'A03' }), 'A03')
})

test('本机回环地址显示为本机，不显示原始地址', () => {
  assert.equal(studentIpText({}, { localIp: '127.0.0.1' }), '内网 IP：本机')
})
