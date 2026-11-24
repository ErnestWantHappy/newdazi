const NEED_INPUT = '\u0000\u0001N\u0001\u0000'

const failureLabels = {
  SYNTAX_ERROR: '参考代码有语法错误，请检查引号、冒号和缩进。',
  RUNTIME_ERROR: '参考代码运行出错，请检查下面的错误详情。',
  TIME_LIMIT: '参考代码运行超时，请检查循环是否能结束。',
  MEMORY_LIMIT: '参考代码超出内存限制，请检查数据规模或资源限制。',
  SERVICE_ERROR: '判题服务暂时异常，请稍后重新验证。'
}

export function programmingValidationReason(row) {
  const errorText = String(row.errorSummary || '')
  const error = errorText.trim() ? errorText : ''
  if (error.includes(NEED_INPUT)) {
    return '测试点输入不足：参考代码还在等待输入，请补足该测试点的输入行数后重新验证。'
  }
  if (row.statusCode === 'WRONG_ANSWER') {
    return row.hint || error || '输出和期望不一致，请核对文字、标点及额外输出。'
  }
  // 运行失败时输出差异只是结果，不能盖住真正的代码错误。
  const label = failureLabels[row.statusCode]
  if (label) return error ? `${label}\n${error}` : label
  return error || row.hint || '验证未通过，请检查参考代码或测试点后重试。'
}

export function programmingValidationOutput(row) {
  const output = row.terminalOutput ?? row.actualOutput
  return output == null || output === '' ? '（空）' : output
}
