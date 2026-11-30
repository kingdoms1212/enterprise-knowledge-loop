// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { create } from 'zustand'

export type WorkTab = { path: string; label: string; code?: string }
type WorkTabState = {
  tabs: WorkTab[]
  open: (tab: WorkTab) => void
  close: (path: string) => void
  clear: () => void
}

export const useWorkTabs = create<WorkTabState>((set) => ({
  tabs: [],
  open: (tab) => set((state) => state.tabs.some((current) => current.path === tab.path)
    ? { tabs: state.tabs.map((current) => current.path === tab.path ? { ...current, ...tab } : current) }
    : { tabs: [...state.tabs, tab] }),
  close: (path) => set((state) => ({ tabs: state.tabs.filter((tab) => tab.path !== path) })),
  clear: () => set({ tabs: [] }),
}))
