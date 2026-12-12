const pad = (value: number) => String(value).padStart(2, '0')

const toDate = (time?: string): Date | null => {
  if (!time) return null
  const normalized = time.includes('T') ? time : time.replace(' ', 'T')
  const date = new Date(normalized)
  return Number.isNaN(date.getTime()) ? null : date
}

/**
 * 格式化时间为 YYYY-MM-DD HH:mm:ss
 */
export const formatTime = (time?: string, format = 'YYYY-MM-DD HH:mm:ss'): string => {
  const date = toDate(time)
  if (!date) return ''

  const map: Record<string, string> = {
    YYYY: String(date.getFullYear()),
    MM: pad(date.getMonth() + 1),
    DD: pad(date.getDate()),
    HH: pad(date.getHours()),
    mm: pad(date.getMinutes()),
    ss: pad(date.getSeconds()),
  }

  return format.replace(/YYYY|MM|DD|HH|mm|ss/g, (key) => map[key] ?? key)
}

/**
 * 格式化日期为 YYYY-MM-DD
 */
export const formatDate = (time?: string): string => formatTime(time, 'YYYY-MM-DD')

/**
 * 格式化为相对时间，如「3 小时前」
 */
export const formatRelativeTime = (time?: string): string => {
  const date = toDate(time)
  if (!date) return ''

  const diff = Date.now() - date.getTime()
  const minute = 60 * 1000
  const hour = 60 * minute
  const day = 24 * hour

  if (diff < minute) return '刚刚'
  if (diff < hour) return `${Math.floor(diff / minute)} 分钟前`
  if (diff < day) return `${Math.floor(diff / hour)} 小时前`
  if (diff < 30 * day) return `${Math.floor(diff / day)} 天前`
  return formatDate(time)
}
