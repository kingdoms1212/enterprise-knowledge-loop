// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { useState } from 'react'
import type { FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Dialog } from '../../../common/components/Dialog'
import { LoadingState, Notice } from '../../../common/components/Feedback'
import { FormField, Select, Textarea } from '../../../common/components/Fields'
import type { Session } from '../../session/api/sessionApi'
import { workspaceKey } from '../../session/model/session'
import { policyApi } from '../api/policyApi'
import type { PolicyEdit, PolicyRule, ResourceKind } from '../api/policyApi'

const actions: Record<string, string> = {
  READ: '보기', SEARCH: '검색', DOWNLOAD: '다운로드', WRITE: '수정',
  DOCUMENT_UPLOAD: '업로드', DOCUMENT_MANAGE: '문서·폴더 관리', MANAGE_ACL: '권한 관리',
}
const directions: Record<string, string> = { EXPAND: '승인 필요', NARROW: '권한 축소', NONE: '권한 동일' }
const origins: Record<string, string> = { TEMPLATE: '부서 기본 정책', INHERITED: '상위 폴더에서 상속', OVERRIDE: '개별 정책' }

export function PolicyRulesDialog({ session, kind, id, onClose, onDone }: {
  session: Session; kind: ResourceKind; id: string; onClose: () => void; onDone: (message: string) => void
}) {
  const [tab, setTab] = useState<'rules' | 'move'>('rules')
  const [edit, setEdit] = useState<PolicyEdit>({ add: [], remove: [], detach: false })
  const [error, setError] = useState('')
  const client = useQueryClient()
  const query = useQuery({ queryKey: [...workspaceKey(session), 'policy-rules', kind, id],
    queryFn: ({ signal }) => policyApi.view(kind, id, signal), retry: false, staleTime: 0 })
  const preview = useMutation({ mutationFn: (value: PolicyEdit) => policyApi.preview(kind, id, value) })
  const save = useMutation({
    mutationFn: (action: () => ReturnType<typeof policyApi.apply>) => action(),
    onSuccess: () => client.invalidateQueries({ queryKey: workspaceKey(session) }),
  })

  const replaceEdit = (value: PolicyEdit) => {
    preview.reset()
    setEdit(value)
    setError('')
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!query.data) return
    const data = query.data
    const fields = new FormData(event.currentTarget)
    const reason = String(fields.get('reason') ?? '').trim()
    if (!reason) { setError('변경 사유를 입력해 주세요.'); return }
    const target = String(fields.get('folder') ?? '')
    const previewHash = preview.data?.hash
    if (tab === 'rules' && !previewHash) return
    setError('')
    try {
      const result = await save.mutateAsync(() => tab === 'move'
        ? policyApi.move(kind, id, { target_folder_id: target || null, keep_override: true, reason, expected_version: data.rowVersion })
        : policyApi.apply(kind, id, { edit, reason, preview_hash: previewHash ?? '', expected_version: data.version }))
      onDone(result.requestId ? '독립 승인 요청을 등록했습니다.' : tab === 'move' ? '이동했습니다.' : '권한 설정을 저장했습니다.')
    } catch (problem) {
      setError(apiErrorMessage(problem, '권한이나 폴더 상태가 변경되었거나 현재 정책에서 가능한 작업이 아닙니다.'))
    }
  }

  function add(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const fields = new FormData(event.currentTarget)
    const principalId = String(fields.get('principal') ?? '')
    const action = String(fields.get('action') ?? '')
    const effect = fields.get('effect') === 'DENY' ? 'DENY' : 'ALLOW'
    if (principalId && !edit.add.some((rule) => rule.principalId === principalId && rule.action === action && rule.effect === effect)) {
      replaceEdit({ ...edit, add: [...edit.add, { principalId, action, effect }] })
    }
  }

  const data = query.data
  const name = (rule: PolicyRule) => data?.principals.find((principal) => principal.id === rule.principalId)?.label ?? rule.principalId
  return <Dialog open title="권한과 이동" onClose={() => { if (!save.isPending) onClose() }}>
    <div className="form-stack">
      {query.isPending && <LoadingState label="권한 조회 중" />}
      {query.isError && <Notice tone="danger">{apiErrorMessage(query.error)}</Notice>}
      {data && <>
        <div className="form-actions">
          <Button aria-pressed={tab === 'rules'} onClick={() => setTab('rules')}>권한</Button>
          {data.destinations.length > 0 && <Button aria-pressed={tab === 'move'} onClick={() => setTab('move')}>이동</Button>}
        </div>
        {tab === 'rules' && <>
          <p>권한 출처 {origins[data.origin] ?? data.origin}</p>
          {data.canEdit && <>
            {data.rules.map((rule, index) => {
              const removing = edit.remove.includes(rule)
              return <div key={index} className="row-between">
                <span>{name(rule)} · {actions[rule.action] ?? rule.action} · {rule.effect === 'ALLOW' ? '허용' : '제외'}</span>
                <Button disabled={save.isPending} onClick={() => replaceEdit({ ...edit,
                  remove: removing ? edit.remove.filter((item) => item !== rule) : [...edit.remove, rule] })}>
                  {removing ? '삭제 취소' : '삭제 예정'}
                </Button>
              </div>
            })}
            {edit.add.map((rule, index) => <div key={index} className="row-between">
              <span>{name(rule)} · {actions[rule.action]} · {rule.effect === 'ALLOW' ? '허용' : '제외'} 추가 예정</span>
              <Button disabled={save.isPending} onClick={() => replaceEdit({ ...edit, add: edit.add.filter((_, at) => at !== index) })}>추가 취소</Button>
            </div>)}
            <form className="form-actions" onSubmit={add}>
              <FormField id="policy-principal" label="대상" required>
                {(props) => <Select {...props} name="principal" required defaultValue="">
                  <option value="" disabled>대상 선택</option>
                  {data.principals.map((principal) => <option key={principal.id} value={principal.id}>{principal.label}</option>)}
                </Select>}
              </FormField>
              <FormField id="policy-action" label="권한">
                {(props) => <Select {...props} name="action">
                  {Object.entries(actions).map(([value, label]) => <option value={value} key={value}>{label}</option>)}
                </Select>}
              </FormField>
              <FormField id="policy-effect" label="효과">
                {(props) => <Select {...props} name="effect"><option value="ALLOW">허용</option><option value="DENY">제외</option></Select>}
              </FormField>
              <Button type="submit" disabled={save.isPending}>규칙 추가</Button>
            </form>
            <label><input type="checkbox" checked={edit.detach} disabled={save.isPending}
              onChange={(event) => replaceEdit({ ...edit, detach: event.target.checked })} /> 상속을 끊고 개별 정책으로 적용</label>
            <div><Button busy={preview.isPending} disabled={save.isPending || (!edit.detach && !edit.add.length && !edit.remove.length)}
              onClick={() => preview.mutate(edit)}>권한 변경 미리보기</Button></div>
            {preview.isError && <Notice tone="danger">{apiErrorMessage(preview.error, '상속 적용 상태나 소유 부서 열람 권한을 확인해 주세요.')}</Notice>}
            {preview.data && <Notice>변경 판정 {directions[preview.data.direction]} · 하위 폴더 {preview.data.folders}개 · 문서 {preview.data.documents}개</Notice>}
          </>}
        </>}
        {(tab === 'move' || preview.data) && <form className="form-stack" onSubmit={(event) => void submit(event)}>
          {tab === 'move' && <FormField id="policy-target" label="대상 폴더" required>
            {(props) => <Select {...props} name="folder" required defaultValue="">
              <option value="" disabled>이동할 폴더 선택</option>
              {data.destinations.map((folder) => <option key={folder.id} value={folder.id}>{folder.name}</option>)}
            </Select>}
          </FormField>}
          <FormField id="policy-reason" label="변경 사유" required>
            {(props) => <Textarea {...props} name="reason" required maxLength={2000} />}
          </FormField>
          {error && <Notice tone="danger" announce>{error}</Notice>}
          <div className="form-actions"><Button variant="primary" type="submit" busy={save.isPending}>
            {tab === 'move' ? '이동 요청' : '변경 요청'}
          </Button></div>
        </form>}
      </>}
      <div className="form-actions"><Button disabled={save.isPending} onClick={onClose}>닫기</Button></div>
    </div>
  </Dialog>
}
