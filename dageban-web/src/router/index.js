import { createRouter, createWebHistory } from 'vue-router'
import MobileLayout from '@/layouts/MobileLayout.vue'
import AdminLayout from '@/layouts/AdminLayout.vue'
import { resolveLayout } from './layout'
import { setupAuthGuard } from './guards'

export { resolveLayout }

/**
 * 两套布局路由壳：
 *  - 普通用户路径 → MobileLayout（手机全屏；桌面浏览器展示 420px 居中预览框 + APK 下载二维码）
 *  - /admin/**     → AdminLayout（桌面宽屏管理后台，需管理员 role=1）
 * meta：title 标题；tab 底部标签；requiresAuth 需登录；requiresAdmin 需管理员；guestOnly 仅未登录；
 *       issue 标注该页面业务将在哪个切片落地。
 */
export const routes = [
  {
    path: '/admin/login',
    name: 'admin-login',
    component: () => import('@/views/admin/AdminLoginView.vue'),
    meta: { layout: 'admin', title: '管理员登录' }
  },
  {
    path: '/admin',
    component: AdminLayout,
    meta: { layout: 'admin', requiresAdmin: true },
    children: [
      { path: '', name: 'admin-dashboard', component: () => import('@/views/admin/DashboardView.vue'), meta: { title: '运行概览', menu: true, icon: '◎' } },
      { path: 'verifies', name: 'admin-verifies', component: () => import('@/views/admin/VerifiesView.vue'), meta: { title: '学籍审核台', menu: true, icon: '✔' } },
      { path: 'reports', name: 'admin-reports', component: () => import('@/views/admin/ReportsView.vue'), meta: { title: '举报工单', menu: true, icon: '⚑' } },
      { path: 'users', name: 'admin-users', component: () => import('@/views/admin/UsersView.vue'), meta: { title: '用户管理', menu: true, icon: '☺' } },
      { path: 'posts', name: 'admin-posts', component: () => import('@/views/admin/PostsView.vue'), meta: { title: '动态治理', menu: true, icon: '▤' } },
      { path: 'sensitive-words', name: 'admin-sensitive-words', component: () => import('@/views/admin/SensitiveWordsView.vue'), meta: { title: '敏感词库', menu: true, icon: '⊘' } },
      { path: ':pathMatch(.*)*', name: 'admin-not-found', component: () => import('@/views/admin/AdminPlaceholder.vue'), meta: { title: '页面不存在', notFound: true } }
    ]
  },
  {
    path: '/',
    component: MobileLayout,
    meta: { layout: 'mobile' },
    children: [
      { path: '', name: 'home', component: () => import('@/views/mobile/HomeView.vue'), meta: { title: '组局广场', tab: 'home' } },
      { path: 'posts', name: 'posts', component: () => import('@/views/mobile/PostsView.vue'), meta: { title: '社区动态', tab: 'posts', requiresAuth: true } },
      { path: 'posts/new', name: 'post-publish', component: () => import('@/views/mobile/PostPublishView.vue'), meta: { title: '发布动态', requiresAuth: true } },
      { path: 'posts/:id(\\d+)', name: 'post-detail', component: () => import('@/views/mobile/PostDetailView.vue'), meta: { title: '动态详情', requiresAuth: true } },
      { path: 'friends', name: 'friends', component: () => import('@/views/mobile/FriendsView.vue'), meta: { title: '搭子好友', requiresAuth: true } },
      { path: 'messages', name: 'messages', component: () => import('@/views/mobile/NotificationsView.vue'), meta: { title: '消息', tab: 'messages', requiresAuth: true } },
      { path: 'me', name: 'me', component: () => import('@/views/mobile/MeView.vue'), meta: { title: '我的', tab: 'me', requiresAuth: true } },
      { path: 'me/edit', name: 'profile-edit', component: () => import('@/views/mobile/ProfileEditView.vue'), meta: { title: '编辑资料', requiresAuth: true } },
      { path: 'verify', name: 'verify', component: () => import('@/views/mobile/VerifyView.vue'), meta: { title: '学籍核验', requiresAuth: true } },
      { path: 'credit/logs', name: 'credit-logs', component: () => import('@/views/mobile/CreditLogsView.vue'), meta: { title: '信誉记录', requiresAuth: true } },
      { path: 'recommendations/users', name: 'recommended-users', component: () => import('@/views/mobile/RecommendedUsersView.vue'), meta: { title: '同频搭子推荐', requiresAuth: true } },
      { path: 'agreement', name: 'agreement', component: () => import('@/views/mobile/LegalDocView.vue'), meta: { title: '用户服务协议', docType: 'agreement' } },
      { path: 'privacy', name: 'privacy', component: () => import('@/views/mobile/LegalDocView.vue'), meta: { title: '隐私政策', docType: 'privacy' } },
      { path: 'gatherings/new', name: 'gathering-publish', component: () => import('@/views/mobile/GatheringPublishView.vue'), meta: { title: '发起组局', requiresAuth: true } },
      { path: 'gatherings/mine', name: 'my-gatherings', component: () => import('@/views/mobile/MyGatheringsView.vue'), meta: { title: '我的组局', requiresAuth: true } },
      { path: 'gatherings/:id(\\d+)/attendance', name: 'gathering-attendance', component: () => import('@/views/mobile/AttendanceView.vue'), meta: { title: '现场出勤点名', requiresAuth: true } },
      { path: 'gatherings/:id(\\d+)/chat', name: 'gathering-chat', component: () => import('@/views/mobile/ChatRoomView.vue'), meta: { title: '组局聊天室', requiresAuth: true, fullHeight: true } },
      { path: 'gatherings/:id(\\d+)', name: 'gathering-detail', component: () => import('@/views/mobile/GatheringDetailView.vue'), meta: { title: '组局详情' } },
      { path: 'users/:id(\\d+)', name: 'user-card', component: () => import('@/views/mobile/UserCardView.vue'), meta: { title: '个人名片', requiresAuth: true } },
      { path: 'login', name: 'login', component: () => import('@/views/mobile/LoginView.vue'), meta: { title: '登录', guestOnly: true } },
      { path: 'register', name: 'register', component: () => import('@/views/mobile/RegisterView.vue'), meta: { title: '校园邮箱注册', guestOnly: true } },
      { path: ':pathMatch(.*)*', name: 'not-found', component: () => import('@/views/mobile/PlaceholderView.vue'), meta: { title: '页面不存在', notFound: true } }
    ]
  }
]

/** 创建路由；传入 auth store 时安装登录/角色守卫 */
export function createAppRouter(history = createWebHistory(import.meta.env.BASE_URL), { auth } = {}) {
  const router = createRouter({
    history,
    routes,
    scrollBehavior: () => ({ top: 0 })
  })
  if (auth) setupAuthGuard(router, auth)
  router.afterEach((to) => {
    if (typeof document === 'undefined') return
    const suffix = resolveLayout(to) === 'admin' ? '搭个伴管理后台' : '搭个伴'
    document.title = to.meta.title ? `${to.meta.title} · ${suffix}` : suffix
  })
  return router
}
