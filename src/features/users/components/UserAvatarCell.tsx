import type { ManagedUser } from '@/types/user-management.types'
import { cn } from '@/lib/utils'

const COLORS = [
  'bg-teal-500', 'bg-blue-500', 'bg-violet-500',
  'bg-rose-500', 'bg-amber-500', 'bg-emerald-500',
]

function avatarColor(name: string) {
  let hash = 0
  for (let i = 0; i < name.length; i++) hash = name.charCodeAt(i) + ((hash << 5) - hash)
  return COLORS[Math.abs(hash) % COLORS.length]
}

interface UserAvatarCellProps {
  user: ManagedUser
}

export function UserAvatarCell({ user }: UserAvatarCellProps) {
  const initials = `${user.firstName[0] ?? ''}${user.lastName[0] ?? ''}`.toUpperCase()
  const fullName = `${user.firstName} ${user.lastName}`
  const color = avatarColor(fullName)

  return (
    <div className="flex items-center gap-3">
      <div
        className={cn(
          'flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-sm font-semibold text-white',
          color
        )}
      >
        {initials}
      </div>
      <div className="min-w-0">
        <p className="truncate text-sm font-medium leading-tight">{fullName}</p>
        <p className="truncate text-xs text-[hsl(var(--muted-foreground))]">{user.email}</p>
      </div>
    </div>
  )
}
