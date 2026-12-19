/**
 * 聊天图片前端压缩工具（Issue #1 §5 / 用户故事 35）：
 *  - 长边限制 ≤ 1280px，输出后端 FileController 支持的 image/jpeg（保证单图远小于 5MB）
 */
export const MAX_IMAGE_EDGE = 1280
export const MAX_UPLOAD_BYTES = 5 * 1024 * 1024

export function computeTargetSize(width, height, maxEdge = MAX_IMAGE_EDGE) {
  const w = Number(width)
  const h = Number(height)
  if (!Number.isFinite(w) || !Number.isFinite(h) || w <= 0 || h <= 0) {
    throw new RangeError('无效的图片尺寸')
  }
  const longest = Math.max(w, h)
  if (longest <= maxEdge) return { width: Math.round(w), height: Math.round(h) }
  const ratio = maxEdge / longest
  return {
    width: Math.max(1, Math.round(w * ratio)),
    height: Math.max(1, Math.round(h * ratio))
  }
}

export async function compressImageFile(file, { maxEdge = MAX_IMAGE_EDGE, quality = 0.82 } = {}) {
  if (!file) throw new Error('请选择图片文件')
  if (typeof document === 'undefined' || typeof URL === 'undefined' || typeof URL.createObjectURL !== 'function') {
    return file
  }

  const objectUrl = URL.createObjectURL(file)
  try {
    const img = await new Promise((resolve, reject) => {
      const el = new Image()
      el.onload = () => resolve(el)
      el.onerror = () => reject(new Error('图片解码失败，请选择 JPG 或 PNG 图片'))
      el.src = objectUrl
    })
    const { width, height } = computeTargetSize(img.naturalWidth || img.width, img.naturalHeight || img.height, maxEdge)
    const canvas = document.createElement('canvas')
    canvas.width = width
    canvas.height = height
    const ctx = canvas.getContext('2d')
    if (!ctx) return file
    ctx.fillStyle = '#ffffff'
    ctx.fillRect(0, 0, width, height)
    ctx.drawImage(img, 0, 0, width, height)

    const blob = await new Promise((resolve, reject) => {
      canvas.toBlob(
        (result) => (result ? resolve(result) : reject(new Error('图片压缩失败'))),
        'image/jpeg',
        quality
      )
    })
    if (blob.size > MAX_UPLOAD_BYTES) {
      throw new Error('压缩后图片仍超过 5MB，请更换较小的图片')
    }
    const baseName = (file.name || 'chat-image').replace(/\.[^.]+$/, '')
    return new File([blob], `${baseName}.jpg`, { type: 'image/jpeg' })
  } finally {
    URL.revokeObjectURL(objectUrl)
  }
}
