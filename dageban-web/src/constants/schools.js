/** 岳麓山大学城三校（与后端 AuthService.SCHOOLS 及默认 GCJ-02 坐标一致） */
export const SCHOOLS = Object.freeze([
  {
    code: 'HNU',
    name: '湖南大学',
    shortName: '湖大',
    domain: 'hnu.edu.cn',
    center: { lat: 28.1802, lng: 112.9445, landmark: '湖大东方红广场' }
  },
  {
    code: 'CSU',
    name: '中南大学',
    shortName: '中南',
    domain: 'csu.edu.cn',
    center: { lat: 28.1558, lng: 112.9367, landmark: '中南南校区' }
  },
  {
    code: 'HUNNU',
    name: '湖南师范大学',
    shortName: '湖师大',
    domain: 'hunnu.edu.cn',
    center: { lat: 28.1897, lng: 112.9442, landmark: '湖师大二里半' }
  }
])

/** 岳麓山大学城选点合法边界（GCJ-02，与后端 PublishRequest 校验一致） */
export const YUELU_BOUNDS = Object.freeze({
  minLat: 28.13,
  maxLat: 28.22,
  minLng: 112.9,
  maxLng: 112.98
})

export function getSchool(code) {
  return SCHOOLS.find((school) => school.code === code) ?? null
}

export function getSchoolCenter(code) {
  return getSchool(code)?.center ?? SCHOOLS[0].center
}

export function schoolName(code) {
  if (code === 'ADMIN') return '平台管理员'
  return getSchool(code)?.name ?? code ?? ''
}

export function schoolShortName(code) {
  if (code === 'ADMIN') return '管理员'
  return getSchool(code)?.shortName ?? code ?? ''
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
