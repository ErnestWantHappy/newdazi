import assert from 'node:assert/strict'
import test from 'node:test'
import { programmingValidationReason, programmingValidationOutput } from '../programmingValidation.js'

const emptyOutputHint = '期望输出是“The world is your oyster.”，程序实际输出是“（空）”。'

test('参考代码缺引号时展示语法错误与原始行号，不被空输出差异覆盖', () => {
  const errorSummary = '  File "main.py", line 4\n    if \'a\'<=i<=e\':\nSyntaxError: unterminated string literal'
  const reason = programmingValidationReason({ statusCode: 'SYNTAX_ERROR', errorSummary, hint: emptyOutputHint })
  assert.match(reason, /参考代码有语法错误/)
  assert.ok(reason.includes(errorSummary))
  assert.ok(!reason.includes(emptyOutputHint))
})

test('运行异常与超时等状态优先展示具体原因，没有详情时仍给出中文解释', () => {
  for (const [statusCode, label] of [
    ['RUNTIME_ERROR', '参考代码运行出错'], ['TIME_LIMIT', '参考代码运行超时'],
    ['MEMORY_LIMIT', '参考代码超出内存限制'], ['SERVICE_ERROR', '判题服务暂时异常']
  ]) {
    assert.ok(programmingValidationReason({ statusCode, hint: emptyOutputHint }).includes(label))
    const reason = programmingValidationReason({ statusCode, errorSummary: '具体错误详情', hint: emptyOutputHint })
    assert.ok(reason.includes(label) && reason.includes('具体错误详情'))
    assert.ok(!reason.includes(emptyOutputHint))
  }
})

test('输入不足标记显示为补足输入的说明，不向老师展示控制字符', () => {
  const reason = programmingValidationReason({ statusCode: 'RUNTIME_ERROR', errorSummary: '\u0000\u0001N\u0001\u0000', hint: emptyOutputHint })
  assert.match(reason, /输入不足/)
  assert.match(reason, /输入行数/)
  assert.ok(!reason.includes('\u0000'))
})

test('额外输出“明文为”导致答案错误时保留期望与实际差异', () => {
  const hint = '期望输出是“The world is your oyster.”，程序实际输出是“明文为： The world is your oyster.”。'
  assert.equal(programmingValidationReason({ statusCode: 'WRONG_ANSWER', hint, errorSummary: 'Wrong Answer' }), hint)
})

test('空字符串与缺失输出显示为空，已有终端顺序与空白字符保持原样', () => {
  for (const row of [{}, { actualOutput: '' }, { terminalOutput: '', actualOutput: '不应覆盖终端输出' }]) {
    assert.equal(programmingValidationOutput(row), '（空）')
  }
  assert.equal(programmingValidationOutput({ actualOutput: '结果' }), '结果')
  assert.equal(programmingValidationOutput({ terminalOutput: '输入：abc\n结果', actualOutput: '结果' }), '输入：abc\n结果')
  assert.equal(programmingValidationOutput({ terminalOutput: ' \n' }), ' \n')
})
