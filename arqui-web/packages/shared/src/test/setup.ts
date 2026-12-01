// jsdom en Vitest no siempre expone un localStorage/sessionStorage funcional al
// evaluar módulos con estado (authStore los lee en el import). Polyfill mínimo,
// el mismo que usan apps/cms y apps/web.
function polyfillStorage(name: 'localStorage' | 'sessionStorage') {
  const existing = (globalThis as Record<string, unknown>)[name] as
    | Storage
    | undefined;
  if (existing && typeof existing.getItem === 'function') return;

  const store = new Map<string, string>();
  const mock: Storage = {
    getItem: (key) => store.get(key) ?? null,
    setItem: (key, value) => {
      store.set(key, String(value));
    },
    removeItem: (key) => {
      store.delete(key);
    },
    clear: () => {
      store.clear();
    },
    key: (index) => [...store.keys()][index] ?? null,
    get length() {
      return store.size;
    },
  };
  Object.defineProperty(globalThis, name, { value: mock, writable: true });
}

polyfillStorage('localStorage');
polyfillStorage('sessionStorage');
