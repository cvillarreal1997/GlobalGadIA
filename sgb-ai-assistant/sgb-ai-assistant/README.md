# GlobalGAD — sgb-ai-assistant + sgf-ai-assistant

## Arquitectura

```
sgf-ai-assistant (React, puerto 3001)
        ↓ POST /ai/chat
sgb-ai-assistant (Spring Boot, puerto 8090)
        ↓ HTTP RestClient
sgb-catastro (Spring Boot, puerto 8080)  ← tu proyecto actual, NO se toca
        ↓
PostgreSQL
```

---

## Pre-requisitos

- Java 24
- Node.js 18+
- Ollama instalado con mistral: `ollama pull mistral`
- sgb-catastro corriendo en puerto 8080

---

## Backend — sgb-ai-assistant

### 1. Compilar y ejecutar

```bash
cd sgb-ai-assistant
mvn clean install -DskipTests
mvn spring-boot:run
```

Corre en **http://localhost:8090**

### 2. Verificar que funciona

```bash
curl http://localhost:8090/ai/health
```

### 3. Probar el chat

```bash
curl -X POST http://localhost:8090/ai/chat \
  -H "Content-Type: application/json" \
  -d '{"mensaje": "Busca el predio con clave 0501-001-000-001"}'
```

---

## Frontend — sgf-ai-assistant

### 1. Instalar dependencias

```bash
cd sgf-ai-assistant
npm install
```

### 2. Ejecutar en desarrollo

```bash
npm run dev
```

Abre **http://localhost:3001**

---

## Agregar un nuevo módulo (ej: Valoración)

### Paso 1 — Crear ValoracionTools.java

```java
@Slf4j
@Component
public class ValoracionTools {

    private final RestClient valoracionRestClient;

    public ValoracionTools(@Qualifier("valoracionRestClient") RestClient client) {
        this.valoracionRestClient = client;
    }

    @Tool(description = "Consulta la valoración de un predio dado su ID")
    public String consultarValoracionPredio(Integer predioId) {
        return valoracionRestClient.get()
                .uri("/valoracion/predios/" + predioId)
                .retrieve()
                .body(String.class);
    }
}
```

### Paso 2 — Agregar al ChatService

```java
// En ChatService.java, agregar el nuevo tool:
.tools(catastroTools, valoracionTools)  // ← solo agregar aquí
```

### Paso 3 — Actualizar application.properties

```properties
globalgad.services.valoracion.url=http://localhost:8081
```

¡Listo! El agente ya sabe usar el nuevo módulo.

---

## Estructura del proyecto

```
sgb-ai-assistant/
├── pom.xml
└── src/main/java/ec/com/intelectus/system/sgb/ai/
    ├── SgbAiAssistantApplication.java
    ├── config/
    │   ├── SecurityConfig.java
    │   └── RestClientConfig.java
    ├── controller/
    │   └── ChatController.java
    ├── service/
    │   └── ChatService.java
    ├── tools/
    │   └── CatastroTools.java     ← agrega más aquí por módulo
    └── dto/
        ├── ChatRequestDTO.java
        └── ChatResponseDTO.java

sgf-ai-assistant/
├── package.json
├── vite.config.ts
└── src/
    ├── main.tsx
    ├── App.tsx
    ├── index.css
    ├── types/
    │   └── chat.types.ts
    ├── services/
    │   └── chatService.ts
    └── components/
        └── ChatPanel.tsx
```
