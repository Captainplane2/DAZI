/** 根据匹配记录判定布局：admin | mobile */
export function resolveLayout(route) {
  return route.matched.some((record) => record.meta.layout === 'admin') ? 'admin' : 'mobile'
}
