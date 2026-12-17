/** 岳麓山大学城三校（与后端 AuthService.SCHOOLS 一致） */
export const SCHOOLS = Object.freeze([
  { code: 'HNU', name: '湖南大学', shortName: '湖大', domain: 'hnu.edu.cn' },
  { code: 'CSU', name: '中南大学', shortName: '中南', domain: 'csu.edu.cn' },
  { code: 'HUNNU', name: '湖南师范大学', shortName: '湖师大', domain: 'hunnu.edu.cn' }
])

export function getSchool(code) {
  return SCHOOLS.find((school) => school.code === code) ?? null
}

export function schoolName(code) {
  if (code === 'ADMIN') return '平台管理员'
  return getSchool(code)?.name ?? code ?? ''
}

/** 校园邮箱校验：仅允许所选学校的基础域或一层子域（如 xx@mail.hnu.edu.cn） */
export function isCampusEmail(email, schoolCode) {
  const school = getSchool(schoolCode)
  if (!school || typeof email !== 'string') return false
  const match = /^[^@\s]+@([^@\s]+)$/.exec(email.trim().toLowerCase())
  if (!match) return false
  const domain = match[1]
  if (domain === school.domain) return true
  if (!domain.endsWith(`.${school.domain}`)) return false
  const sub = domain.slice(0, -(school.domain.length + 1))
  return sub.length > 0 && !sub.includes('.')
}

/** 密码规则（与后端一致）：至少 8 个字符且不超过 72 个 UTF-8 字节；合法返回空字符串 */
export function passwordProblem(password) {
  if (!password || password.length < 8) return '密码至少 8 个字符'
  if (new TextEncoder().encode(password).length > 72) return '密码不能超过 72 字节'
  return ''
}

export const GENDER_LABEL = Object.freeze({ 1: '男', 2: '女' })
