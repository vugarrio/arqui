---
name: decision-tree
description: Use when deciding whether a Java microservice should use multi-module Maven/Gradle or single-module architecture. Use before starting a new service or when evaluating an existing one.
---

# Decision Tree — Multi-Módulo vs Single Module

Evalúa el contexto del servicio y emite una recomendación con criterio senior, no con dogma.

## El árbol de decisión

```
¿Cuántos casos de uso tiene (o tendrá) el servicio?
│
├── MENOS de 5
│   └── → SINGLE MODULE con packages bien separados
│         Razón: overhead de 4 pom.xml no aporta valor
│
└── MÁS de 5 → ¿Cuántas personas trabajan en el servicio?
    │
    ├── 1-2 personas
    │   └── → SINGLE MODULE (si entienden la arquitectura)
    │         Opción: añadir ArchUnit para enforcement
    │
    └── 3+ personas → ¿El dominio tiene lógica de negocio rica?
        │
        ├── NO (básicamente CRUD, reglas triviales)
        │   └── → SINGLE MODULE
        │         Razón: hexagonal multi-módulo en CRUD = sobreingeniería
        │
        └── SÍ (aggregates, reglas complejas, eventos de dominio)
            └── → MULTI-MÓDULO
                  Razón: el compilador protege el dominio de los juniors
```

## Señales de "lógica rica" (→ multi-módulo justificado)

- El dominio tiene estados complejos con transiciones con reglas de negocio
- Hay Aggregate Roots con invariantes que se deben proteger
- Existen Domain Events y posiblemente Sagas o CQRS
- El equipo tiene o tendrá desarrolladores nuevos en el proyecto

## Señales de "no lo necesitas" (→ single module)

- El servicio es básicamente CRUD sobre una BD
- Equipo de 1-2 personas que conocen bien la arquitectura
- Es un POC o prototipo
- Build time es crítico (CI/CD varias veces al día sin caché configurada)
- El equipo no tiene experiencia con multi-módulo y no hay tiempo de formación

## Coste real de cada opción

| Factor | Single Module | Multi-Módulo |
|--------|--------------|--------------|
| Complejidad de setup | Baja | Media-Alta |
| Tiempo de build | Rápido | +20-50% sin caché |
| Enforcement arquitectónico | Manual / ArchUnit | Compilador |
| Curva de aprendizaje | Baja | Media |
| Riesgo de violaciones | Medio (disciplina humana) | Bajo (compilador) |

## La alternativa intermedia: Single Module + ArchUnit

Cuando el equipo es pequeño pero quieres enforcement automatizado:

```java
@AnalyzeClasses(packages = "es.ugarrio.arqui.servicio")
class ArchitectureRulesTest {

    @ArchTest
    static final ArchRule domainMustNotDependOnSpring =
        noClasses().that().resideInAPackage("..domain..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework..", "javax.persistence..");

    @ArchTest
    static final ArchRule applicationMustNotDependOnInfrastructure =
        noClasses().that().resideInAPackage("..application..")
            .should().dependOnClassesThat()
            .resideInAPackage("..infrastructure..");
}
```

ArchUnit es el punto intermedio: enforcement automatizado sin overhead de build.

## Proceso

1. Pregunta al usuario los datos necesarios para recorrer el árbol
2. Emite la recomendación con la razón concreta (no genérica)
3. Señala el coste de la decisión
4. Si recomiendas multi-módulo, ofrece generar la estructura con `/gen-domain`
5. Si recomiendas single module + ArchUnit, ofrece generar los tests de arquitectura
