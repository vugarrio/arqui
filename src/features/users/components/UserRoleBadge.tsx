import { Badge } from '@/components/ui/badge'

interface UserRoleBadgeProps {
  roles: string[]
}

function formatRole(role: string): string {
  return role.replace(/^ROLE_/, '')
}

export function UserRoleBadge({ roles }: UserRoleBadgeProps) {
  if (roles.length === 0) {
    return <span className="text-xs text-[hsl(var(--muted-foreground))]">Sin roles</span>
  }

  return (
    <div className="flex flex-wrap gap-1">
      {roles.map((role) => (
        <Badge key={role} variant="secondary" className="text-xs">
          {formatRole(role)}
        </Badge>
      ))}
    </div>
  )
}
