import { useEffect, useRef, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { Button } from '../../common/components/Button'
import { Badge, Notice } from '../../common/components/Feedback'
import { apiErrorMessage } from '../../common/api/client'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { voiceApi } from '../../features/voice/api/voiceApi'
import { workspaceKey } from '../../features/session/model/session'
import { WorkQueue } from '../../common/components/WorkQueue'
import styles from '../../common/components/Workspace.module.css'
import { formatDateTime } from '../../common/utils/dateTime'
import { uuidPattern } from '../../common/utils/uuid'
import type { Session } from '../../features/session/api/sessionApi'
import { useAssignments, useSession } from '../../features/session/model/session'

const demoTools = import.meta.env.DEV
import { VoiceDetailPanel } from '../../features/voice/components/VoiceDetailPanel'
import { VoiceImportDialog } from '../../features/voice/components/VoiceImportDialog'
import { VoiceIntakeDialog } from '../../features/voice/components/VoiceIntakeDialog'
import { VoiceStatus } from '../../features/voice/components/VoiceStatus'
import { useVoiceCapabilities, useVoiceQueue } from '../../features/voice/model/voice'

export function VoiceIntakePage() {
  const { data: session } = useSession()
  return session ? <VoiceWorkspace session={session} /> : null
}

function VoiceWorkspace({ session }: { session: Session }) {
  const [params, setParams] = useSearchParams()
  const navigate = useNavigate()
  const [intake, setIntake] = useState(false)
  const [importing, setImporting] = useState(false)
  const [imported, setImported] = useState<{ accepted_count: number; duplicate_count: number } | null>(null)
  const [created, setCreated] = useState('')
  const queue = useVoiceQueue(session)
  const client = useQueryClient()
  const samples = useMutation({ mutationFn: () => voiceApi.createSamples(crypto.randomUUID()),
    onSuccess: () => client.invalidateQueries({ queryKey: [...workspaceKey(session), 'voice', 'queue'] }) })
  const capabilities = useVoiceCapabilities(session)
  const assignments = useAssignments(session)
  const selectedDepartment = assignments.data?.find(({ id }) => id === session.assignmentId)
  const department = selectedDepartment && { id: selectedDepartment.departmentId, name: selectedDepartment.departmentName }
  const id = params.get('voice') ?? ''
  const selected = uuidPattern.test(id)
  const targetHeading = useRef<HTMLHeadingElement>(null)
  const previouslySelected = useRef(false)
  const items = queue.data?.pages.flatMap((page) => page.items) ?? []

  useEffect(() => {
    if (selected || previouslySelected.current) targetHeading.current?.focus()
    previouslySelected.current = selected
  }, [selected])

  return <div className={styles.page}>
    <header className={styles.heading}>
      <div><p className={styles.crumb}>01 / INTAKE · TRIAGE</p><h1>VOC 수신함</h1>
        <p className={styles.intro}>접수된 문의를 확인하고 분류와 담당 부서를 확정합니다.</p></div>
      {department && <div className={styles.row}>
        {capabilities.data?.csvImport && <Button onClick={() => { setImported(null); setImporting(true) }}>CSV 반입</Button>}
        {demoTools && capabilities.data?.intake && <Button busy={samples.isPending}
          onClick={() => samples.mutate()}>샘플 VOC 3건 생성</Button>}
        {capabilities.data?.intake && <Button variant="primary" onClick={() => setIntake(true)}>새 VOC 접수</Button>}
      </div>}
    </header>
    {samples.isSuccess && <Notice tone="success" announce>시연용 가상 VOC 3건을 접수했습니다.</Notice>}
    {samples.isError && <Notice tone="danger" announce>{apiErrorMessage(samples.error,
      '오늘 만든 샘플 VOC가 이미 있습니다.')}</Notice>}
    {imported && <Notice tone="success" announce>
      VOC {imported.accepted_count}건 접수, 중복 {imported.duplicate_count}건 제외
    </Notice>}
    {created === id && created && <Notice tone="success" announce>VOC를 접수하고 정제 작업을 요청했습니다.</Notice>}
    <div className={styles.columns}>
      <section className={styles.panel} aria-labelledby="voice-queue-heading">
        <h2 className={styles.panelHeading} id="voice-queue-heading"
          ref={selected ? undefined : targetHeading} tabIndex={-1}>접수 대기열</h2>
        <WorkQueue items={items.map((item) => ({ id: item.id, title: item.title ?? '제목 없는 VOC',
          metadata: formatDateTime(item.receivedAt), status: <>
            <VoiceStatus value={item.triageStatus} />
            {item.synthetic && <Badge tone="neutral">포트폴리오 시연용 가상 VOC</Badge>}
          </> }))}
          selected={id} loading={queue.isPending} error={queue.isError ? queue.error : null}
          hasMore={queue.hasNextPage} loadingMore={queue.isFetchingNextPage} noun="VOC" layout={selected ? undefined : 'table'}
          onSelect={(selected) => setParams({ voice: selected })}
          onRetry={() => queue.refetch()} onMore={() => queue.fetchNextPage()} />
      </section>
      {selected && <section className={styles.panel} aria-labelledby="voice-detail-heading">
        <header className={styles.panelHeading}><div className={styles.row}>
          <h2 id="voice-detail-heading" ref={targetHeading} tabIndex={-1}>접수 상세</h2>
          <Button onClick={() => setParams({})}>상세 닫기</Button>
        </div></header>
        <VoiceDetailPanel key={id} session={session} id={id} department={department}
          onCase={(caseId) => navigate('/cases?case=' + encodeURIComponent(caseId))} />
      </section>}
    </div>
    {importing && department && <VoiceImportDialog session={session} department={department}
      onClose={() => setImporting(false)} onDone={(count) => { setImporting(false); setImported(count) }} />}
    {intake && department && <VoiceIntakeDialog session={session} department={department}
      onClose={() => setIntake(false)} onDone={(voice) => { setIntake(false); setCreated(voice); setParams({ voice }) }} />}
  </div>
}
