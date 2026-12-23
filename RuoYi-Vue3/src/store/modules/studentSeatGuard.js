import { defineStore } from 'pinia'
import { getClassroomSeatGuardStatus } from '@/api/business/studentHome'
import useUserStore from './user'

export default defineStore('studentSeatGuard', {
  state: () => ({
    blocked: false,
    checked: false,
    checkedAccount: null,
    lessonId: null,
    detail: null,
    requestId: 0
  }),
  actions: {
    syncFromLesson(res, accountId) {
      if (!accountId) return
      this.checked = true
      this.checkedAccount = accountId
      this.blocked = Boolean(res?.seatGuardBlocked)
      this.lessonId = res?.lessonId || null
      this.detail = res?.seatGuard || null
    },
    markBlocked(message, accountId) {
      if (!accountId) return
      this.checked = true
      this.checkedAccount = accountId
      this.blocked = true
      this.detail = {
        ...(this.detail || {}),
        message: message || this.detail?.message || '当前账号与本节课确认的机位不一致'
      }
    },
    async checkCurrent(accountId, { force = false } = {}) {
      if (!accountId) return false
      if (!force && this.checked && this.checkedAccount === accountId) {
        return this.blocked
      }
      const reqId = ++this.requestId
      try {
        const res = await getClassroomSeatGuardStatus()
        if (reqId !== this.requestId || useUserStore().id !== accountId) {
          return this.checkedAccount === accountId ? this.blocked : false
        }
        const data = res?.data || {}
        this.checked = true
        this.checkedAccount = accountId
        this.blocked = Boolean(data.active && data.allowed === false)
        this.lessonId = data.lessonId || null
        this.detail = data
        return this.blocked
      } catch {
        return this.checkedAccount === accountId ? this.blocked : false
      }
    },
    reset() {
      this.requestId += 1
      this.blocked = false
      this.checked = false
      this.checkedAccount = null
      this.lessonId = null
      this.detail = null
    }
  }
})
