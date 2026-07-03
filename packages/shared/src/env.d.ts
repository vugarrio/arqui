// Tipado de import.meta.env sin depender de vite/client:
// este paquete se compila como fuente dentro de cada app Vite.
interface ImportMetaEnv {
  readonly VITE_API_BASE_URL: string;
  readonly DEV: boolean;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
