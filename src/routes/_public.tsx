import { createFileRoute, Outlet } from '@tanstack/react-router'
import { PublicHeader } from '@/components/layout/PublicHeader'

export const Route = createFileRoute('/_public')({
  component: PublicLayout,
})

function PublicLayout() {
  return (
    <div className="flex min-h-svh flex-col bg-muted">
      <PublicHeader />
      <main className="flex flex-1 flex-col items-center justify-center p-6">
        <Outlet />
      </main>
    </div>
  )
}
