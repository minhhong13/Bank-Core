const readOnlyRequested = import.meta.env.VITE_READ_ONLY_OIDC === 'true'

if (readOnlyRequested && import.meta.env.VITE_DATA_SOURCE !== 'api') {
  throw new Error('Báo cáo OIDC chỉ hoạt động khi VITE_DATA_SOURCE=api.')
}

export const readOnlyReportsEnabled = readOnlyRequested
export const readOnlyIdentityEnabled = import.meta.env.VITE_READ_ONLY_IDENTITY === 'true'
