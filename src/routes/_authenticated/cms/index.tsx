import { createFileRoute } from '@tanstack/react-router'
import { useAuthStore, selectUserName } from '@/stores/authStore'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Users } from 'lucide-react'

function DashboardPage() {
  const userName = useAuthStore(selectUserName)

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">
          Bienvenido, {userName}
        </h1>
        <p className="text-[hsl(var(--muted-foreground))]">
          Panel de administracion del CMS
        </p>
      </div>

      <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
        <Card>
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <CardTitle className="text-sm font-medium">Usuarios totales</CardTitle>
            <Users className="h-4 w-4 text-[hsl(var(--muted-foreground))]" />
          </CardHeader>
          <CardContent>
            <div className="text-2xl font-bold">—</div>
            <p className="text-xs text-[hsl(var(--muted-foreground))]">
              Ve a la seccion de usuarios para gestionar
            </p>
          </CardContent>
        </Card>
      </div>
    </div>
  )
}

export const Route = createFileRoute('/_authenticated/cms/')({
  component: DashboardPage,
})
