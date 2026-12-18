import { YUELU_BOUNDS } from '@/constants/schools'

const PI = Math.PI
const EARTH_A = 6378245.0
const EARTH_EE = 0.00669342162296594323

function outOfChina(lat, lng) {
  return lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271
}

function transformLat(x, y) {
  let ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x))
  ret += ((20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0) / 3.0
  ret += ((20.0 * Math.sin(y * PI) + 40.0 * Math.sin((y / 3.0) * PI)) * 2.0) / 3.0
  ret += ((160.0 * Math.sin((y / 12.0) * PI) + 320 * Math.sin((y * PI) / 30.0)) * 2.0) / 3.0
  return ret
}

function transformLng(x, y) {
  let ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x))
  ret += ((20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0) / 3.0
  ret += ((20.0 * Math.sin(x * PI) + 40.0 * Math.sin((x / 3.0) * PI)) * 2.0) / 3.0
  ret += ((150.0 * Math.sin((x / 12.0) * PI) + 300.0 * Math.sin((x / 30.0) * PI)) * 2.0) / 3.0
  return ret
}

/**
 * 离线 WGS-84 → GCJ-02（火星坐标）纠偏，解决浏览器/手机 GPS 与高德地图在长沙约 400～500 米偏差。
 * 保留 6 位小数对齐后端 DECIMAL(10,6)。
 */
export function wgs84ToGcj02(lat, lng) {
  const numLat = Number(lat)
  const numLng = Number(lng)
  if (!Number.isFinite(numLat) || !Number.isFinite(numLng)) {
    throw new RangeError('经纬度必须为有限数值')
  }
  if (outOfChina(numLat, numLng)) {
    return { lat: Number(numLat.toFixed(6)), lng: Number(numLng.toFixed(6)) }
  }
  let dLat = transformLat(numLng - 105.0, numLat - 35.0)
  let dLng = transformLng(numLng - 105.0, numLat - 35.0)
  const radLat = (numLat / 180.0) * PI
  let magic = Math.sin(radLat)
  magic = 1 - EARTH_EE * magic * magic
  const sqrtMagic = Math.sqrt(magic)
  dLat = (dLat * 180.0) / (((EARTH_A * (1 - EARTH_EE)) / (magic * sqrtMagic)) * PI)
  dLng = (dLng * 180.0) / ((EARTH_A / sqrtMagic) * Math.cos(radLat) * PI)
  return {
    lat: Number((numLat + dLat).toFixed(6)),
    lng: Number((numLng + dLng).toFixed(6))
  }
}

/** 球面 Haversine 直线距离（米），与服务端 SQL 公式保持一致 */
export function haversineMeters(lat1, lng1, lat2, lng2) {
  const toRad = (deg) => (deg * PI) / 180
  const dLat = toRad(lat2 - lat1)
  const dLng = toRad(lng2 - lng1)
  const a =
    Math.pow(Math.sin(dLat / 2), 2) +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.pow(Math.sin(dLng / 2), 2)
  return Math.round(12742000 * Math.asin(Math.sqrt(Math.min(1, a))))
}

/** 校验选点是否位于岳麓山大学城合法范围（GCJ-02） */
export function isInYueluBounds(lat, lng) {
  const nLat = Number(lat)
  const nLng = Number(lng)
  return (
    Number.isFinite(nLat) &&
    Number.isFinite(nLng) &&
    nLat >= YUELU_BOUNDS.minLat &&
    nLat <= YUELU_BOUNDS.maxLat &&
    nLng >= YUELU_BOUNDS.minLng &&
    nLng <= YUELU_BOUNDS.maxLng
  )
}
