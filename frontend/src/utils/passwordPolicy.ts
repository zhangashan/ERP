/** 强密码策略（HIGH-02）：长度 8~64，且大写字母、小写字母、数字、特殊字符中至少包含三类。 */
export const STRONG_PASSWORD_HINT = '8~64 位，需至少包含大写字母、小写字母、数字、特殊字符中的三类'

export function isStrongPassword(value: string): boolean {
  if (value.length < 8 || value.length > 64) return false
  let kinds = 0
  if (/[A-Z]/.test(value)) kinds += 1
  if (/[a-z]/.test(value)) kinds += 1
  if (/[0-9]/.test(value)) kinds += 1
  if (/[^A-Za-z0-9]/.test(value)) kinds += 1
  return kinds >= 3
}

export function strongPasswordValidator(_rule: unknown, value: string, callback: (error?: Error) => void) {
  if (!value) {
    callback()
    return
  }
  if (!isStrongPassword(value)) callback(new Error(STRONG_PASSWORD_HINT))
  else callback()
}
