import { describe, expect, it } from 'vitest'
import { isCampusEmail, passwordProblem, schoolName } from '../schools'

describe('三校校园邮箱校验', () => {
  it.each([
    ['s123@hnu.edu.cn', 'HNU', true],
    ['S123@HNU.EDU.CN', 'HNU', true],
    ['s123@mail.hnu.edu.cn', 'HNU', true],
    ['s123@a.b.hnu.edu.cn', 'HNU', false],
    ['s123@xhnu.edu.cn', 'HNU', false],
    ['s123@csu.edu.cn', 'HNU', false],
    ['s123@csu.edu.cn', 'CSU', true],
    ['s123@hunnu.edu.cn', 'HUNNU', true],
    ['s123@hunnu.edu.cn', 'HNU', false],
    ['s123@qq.com', 'HNU', false],
    ['not-an-email', 'HNU', false],
    ['s123@hnu.edu.cn', 'PKU', false]
  ])('%s + %s → %s', (email, school, expected) => {
    expect(isCampusEmail(email, school)).toBe(expected)
  })
})

describe('密码规则', () => {
  it('至少 8 个字符且不超过 72 字节', () => {
    expect(passwordProblem('1234567')).not.toBe('')
    expect(passwordProblem('12345678')).toBe('')
    expect(passwordProblem('a'.repeat(72))).toBe('')
    expect(passwordProblem('a'.repeat(73))).not.toBe('')
    expect(passwordProblem('密'.repeat(25))).not.toBe('') // 25 × 3 = 75 字节
  })
})

describe('学校名称', () => {
  it('返回中文校名，管理员特殊处理', () => {
    expect(schoolName('CSU')).toBe('中南大学')
    expect(schoolName('ADMIN')).toBe('平台管理员')
  })
})
