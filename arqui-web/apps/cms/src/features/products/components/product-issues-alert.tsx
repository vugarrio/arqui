import { AlertTriangle } from 'lucide-react';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';

interface ProductIssuesAlertProps {
  title: string;
  issues: string[];
  variant?: 'default' | 'destructive';
}

/**
 * Muestra tal cual las carencias de completitud (422 `missing[]` al publicar/editar)
 * o los avisos de masterdata desconocida (`masterdataWarnings[]` al crear/editar en
 * borrador). El backend ya redacta el mensaje en lenguaje de negocio — no se reescribe.
 */
export function ProductIssuesAlert({
  title,
  issues,
  variant = 'destructive',
}: ProductIssuesAlertProps) {
  if (issues.length === 0) return null;

  return (
    <Alert variant={variant}>
      <AlertTriangle />
      <AlertTitle>{title}</AlertTitle>
      <AlertDescription>
        <ul className="list-disc space-y-0.5 pl-4">
          {issues.map((issue) => (
            <li key={issue}>{issue}</li>
          ))}
        </ul>
      </AlertDescription>
    </Alert>
  );
}
