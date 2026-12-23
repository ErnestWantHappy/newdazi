/** 清理历史遗留的同传浏览器客户端编号，登录不再复用旧会话，避免机房多台电脑跨机误杀。 */
export function clearLegacyLoginClient() {
  try {
    if (typeof localStorage !== 'undefined') {
      localStorage.removeItem('platform-login-client')
    }
  } catch (_) {
    // 存储被禁用时忽略清理异常，不阻断正常登录流程。
  }
}

export function getLoginClient() {
  clearLegacyLoginClient()
  return undefined
}
