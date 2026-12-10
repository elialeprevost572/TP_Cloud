import type { ChapterSummary } from '../types'

export default function AnalysisBadge({ chapter }: { chapter: Pick<ChapterSummary, 'analysisStatus' | 'candidatesCount' | 'ambiguousCount'> }) {
  if (chapter.analysisStatus === 'ANALYSE_EN_ATTENTE')
    return <span className="tag bg-amber-100 text-amber-800 dark:bg-amber-900 dark:text-amber-200">Analyse en attente</span>
  if (chapter.analysisStatus === 'ANALYSE_TERMINEE')
    return (
      <span className="tag">
        {chapter.candidatesCount} occurrence(s){chapter.ambiguousCount > 0 && <b className="text-orange-600"> · {chapter.ambiguousCount} à trancher</b>}
      </span>
    )
  return <span className="tag">Non analysé</span>
}
