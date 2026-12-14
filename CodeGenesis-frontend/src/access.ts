import { useLoginUserStore } from '@/stores/loginUser'
import { message } from 'ant-design-vue'
import router from '@/router'

// 是否为首次获取登录用户
let firstFetchLoginUser = true

/**
 * 全局权限校验
 */
router.beforeEach(async (to, from, next) => {
  const loginUserStore = useLoginUserStore()
  let loginUser = loginUserStore.loginUser
  // 确保页面刷新，首次加载时，能够等后端返回用户信息后再校验权限
  if (firstFetchLoginUser) {
    try {
      await loginUserStore.fetchLoginUser()
      loginUser = loginUserStore.loginUser
    } catch (error) {
      console.error('获取登录用户信息失败：', error)
    } finally {
      firstFetchLoginUser = false
    }
  }
  if (to.path.startsWith('/admin')) {
    if (!loginUser?.id) {
      message.warning('请先登录')
      next({ path: '/user/login', query: { redirect: to.fullPath } })
      return
    }
    if (loginUser.userRole !== 'admin') {
      message.error('没有权限')
      next('/')
      return
    }
  }
  if (to.path.startsWith('/app/edit/') && !loginUser?.id) {
    message.warning('请先登录')
    next({ path: '/user/login', query: { redirect: to.fullPath } })
    return
  }
  next()
})
