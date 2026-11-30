// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { AppProviders } from './app/providers/AppProviders'
import { AppRouter } from './app/router/AppRouter'
import './common/styles/base.css'

createRoot(document.getElementById('root')!).render(
  <StrictMode><AppProviders><AppRouter /></AppProviders></StrictMode>,
)
