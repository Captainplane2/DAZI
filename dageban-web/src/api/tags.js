import { http } from './http'

/** 与后端 Tags.CATALOG 对齐的兜底受控词库（离线或首屏未返回前使用） */
export const DEFAULT_TAG_CATALOG = Object.freeze({
  interests: {
    约饭: ['火锅', '烧烤', '咖啡', '奶茶', '探店', '食堂', '甜品', '夜宵'],
    自习: ['考研', '考公', '图书馆', '英语', '四六级', '编程', '阅读', '期末复习'],
    运动: ['羽毛球', '篮球', '乒乓球', '足球', '排球', '跑步', '健身', '游泳', '骑行', '网球'],
    桌游: ['狼人杀', '剧本杀', '密室逃脱', '卡牌', '棋类', '桌游'],
    出游: ['徒步', '爬山', '露营', '摄影', '看展', '逛街', '城市漫步'],
    其他: ['音乐', '电影', '动漫', '游戏', '唱歌', '志愿服务']
  },
  habits: ['早起', '夜猫子', '周末', '工作日', '安静', '慢热', '社恐友好', '新手友好', '轻松休闲', '竞技', '准时', 'AA制', '不喝酒', '不抽烟'],
  reviewTags: ['准时', '好相处', '靠谱', '氛围好', '沟通顺畅', '热心组织', '迟到', '临时变动多', '沟通不顺畅'],
  feedbackTags: ['组织给力', '氛围超棒', '物超所值', '节奏舒适', '略显冷场', '与描述有出入'],
  maxPreset: 7,
  maxCustom: 2,
  maxCustomLength: 12
})

let cachedCatalog = null

/** GET /api/tags：获取受控预设标签词库与上限配置 */
export async function getTagCatalog(config) {
  if (cachedCatalog && !config?.force) return cachedCatalog
  const data = await http.get('/api/tags', config)
  if (data && data.interests) cachedCatalog = data
  return data || DEFAULT_TAG_CATALOG
}

export function clearTagCatalogCache() {
  cachedCatalog = null
}

/** GET /api/recommendations/users：同频成员推荐列表（不含他人数字信誉分） */
export function getRecommendedUsers({ page = 1, size = 10 } = {}, config) {
  return http.get('/api/recommendations/users', { params: { page, size }, ...config })
}
