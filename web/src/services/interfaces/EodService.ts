import type { EodProgress, EodRun, UserSession } from '../../types/bank'
export interface EodService {
  listRuns(actor: UserSession): Promise<EodRun[]>
  run(actor: UserSession, date: string, onProgress?: (progress: EodProgress) => void): Promise<EodRun>
}
