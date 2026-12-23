import router from '@/router'
import { clearSeatHelperToken } from '@/utils/seatHelper'
import usePermissionStore from '@/store/modules/permission'
import useStudentSpace from '@/store/modules/studentSpace'
import useStudentSeatGuardStore from '@/store/modules/studentSeatGuard'
import { ElMessageBox, } from 'element-plus'
import { login, logout, getInfo, selectSchool as selectSchoolApi } from '@/api/login'
import { getToken, setToken, removeToken, needsSchoolSelection, setSchoolSelectionPending } from '@/utils/auth'
import { isHttp, isEmpty } from "@/utils/validate"
import defAva from '@/assets/images/profile.jpg'

const useUserStore = defineStore(
  'user',
  {
    state: () => ({
      token: getToken(),
      id: '',
      name: '',
      nickName: '',
      avatar: '',
      roles: [],
      permissions: [],
      schools: [],
      currentDeptId: null,
      needsSchoolSelection: needsSchoolSelection(),
      needChangePwd: false,
      smsReady: false,
      smsEnabled: false,
      passwordChangeLocked: false
    }),
    actions: {
      // 登录
      login(userInfo) {
        const username = userInfo.username.trim()
        const password = userInfo.password
        const code = userInfo.code
        const uuid = userInfo.uuid
        return new Promise((resolve, reject) => {
          login(username, password, code, uuid).then(res => {
            setSchoolSelectionPending(!!res.needsSchoolSelection)
            setToken(res.token)
            useStudentSeatGuardStore().reset()
            this.smsReady = false
            sessionStorage.setItem('teacherBindPending', '1')
            this.token = res.token
            this.roles = []
            usePermissionStore().routesReady = false
            const schools = Array.isArray(res.schools) ? res.schools : []
            this.schools = schools
            const fallbackDeptId = schools.length === 1 ? schools[0].deptId : null
            this.currentDeptId = res.currentDeptId ?? fallbackDeptId ?? null
            this.needsSchoolSelection = !!res.needsSchoolSelection
            resolve(res)
          }).catch(error => {
            reject(error)
          })
        })
      },
      // 获取用户信息
      getInfo() {
        return new Promise((resolve, reject) => {
          getInfo().then(res => {
            const user = res.user
            let avatar = user.avatar || ""
            if (!isHttp(avatar)) {
              avatar = (isEmpty(avatar)) ? defAva : import.meta.env.VITE_APP_BASE_API + avatar
            }
            if (res.roles && res.roles.length > 0) { // 验证返回的roles是否是一个非空数组
              this.roles = res.roles
              this.permissions = res.permissions
            } else {
              this.roles = ['ROLE_DEFAULT']
            }
            this.id = user.userId
            this.name = user.userName
            this.nickName = user.nickName
            this.avatar = avatar
            const schools = Array.isArray(res.schools) ? res.schools : []
            this.schools = schools
            if (res.currentDeptId) {
              this.currentDeptId = res.currentDeptId
            } else if (!this.currentDeptId && schools.length === 1) {
              this.currentDeptId = schools[0].deptId
            }
            this.needsSchoolSelection = needsSchoolSelection()
            this.passwordChangeLocked = !!res.passwordChangeLocked
            this.smsEnabled = !!res.teacherSms
            this.smsReady = this.smsEnabled && this.roles.includes('teacher') && !res.isDefaultModifyPwd && !res.isPasswordExpired
            /* 初始密码提示 */
            if(!this.passwordChangeLocked && res.isDefaultModifyPwd) {
              ElMessageBox.confirm('您的密码还是初始密码，请修改密码！',  '安全提示', {  confirmButtonText: '确定',  cancelButtonText: '取消',  type: 'warning' }).then(() => {
                router.push({ name: 'Profile', params: { activeTab: 'resetPwd' } })
              }).catch(() => {})
            }
            /* 过期密码提示 */
            if(!this.passwordChangeLocked && !res.isDefaultModifyPwd && res.isPasswordExpired) {
              ElMessageBox.confirm('您的密码已过期，请尽快修改密码！',  '安全提示', {  confirmButtonText: '确定',  cancelButtonText: '取消',  type: 'warning' }).then(() => {
                router.push({ name: 'Profile', params: { activeTab: 'resetPwd' } })
              }).catch(() => {})
            }
            resolve(res)
          }).catch(error => {
            reject(error)
          })
        })
      },
      // 退出系统
      logOut() {
        clearSeatHelperToken()
        return new Promise((resolve, reject) => {
          logout(this.token).catch(() => {}).finally(() => {
            this.token = ''
            this.roles = []
            this.permissions = []
            this.smsReady = false
            this.smsEnabled = false
            sessionStorage.removeItem('teacherBindPending')
            this.schools = []
            this.currentDeptId = null
            this.needsSchoolSelection = false
            this.needChangePwd = false
            this.passwordChangeLocked = false
            useStudentSpace().reset()
            useStudentSeatGuardStore().reset()
            usePermissionStore().routesReady = false
            removeToken()
            resolve()
          })
        })
      },
      selectSchool(deptId) {
        return new Promise((resolve, reject) => {
          selectSchoolApi(deptId).then(res => {
            setSchoolSelectionPending(false)
            setToken(res.token)
            this.token = res.token
            this.currentDeptId = deptId
            this.needsSchoolSelection = false
            resolve(res)
          }).catch(error => {
            reject(error)
          })
        })
      }
    }
  })

export default useUserStore
