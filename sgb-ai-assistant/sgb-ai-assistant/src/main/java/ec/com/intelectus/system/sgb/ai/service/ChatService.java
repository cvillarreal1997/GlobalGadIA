package ec.com.intelectus.system.sgb.ai.service;

import ec.com.intelectus.system.sgb.ai.dto.ChatRequestDTO;
import ec.com.intelectus.system.sgb.ai.dto.ChatResponseDTO;
import ec.com.intelectus.system.sgb.ai.tools.catastro.certificados.BusquedaPrediosTools;
import ec.com.intelectus.system.sgb.ai.tools.catastro.configuraciones.BarriosCallesTools;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

    private final AnthropicChatModel anthropicChatModel; // ← CAMBIO
    private final BusquedaPrediosTools busquedaPrediosTools;
    private final BarriosCallesTools barriosCallesTools;

    private ChatClient chatClient;

    private static final Set<String> SALUDOS = Set.of(
            "hola", "hi", "hey", "buenos días", "buenas tardes", "buenas noches",
            "buenas", "buen día", "saludos", "hello", "ola", "holas", "buenas!"
    );

    private static final String MENSAJE_BIENVENIDA = """
            ¡Hola! 👋 Soy **GAD Assistant**, tu asistente del Sistema Catastral GlobalGAD.

            Puedo ayudarte con lo siguiente:

            🏠 **Predios** — buscar por clave catastral, propietario o dirección
            👤 **Propietarios** — buscar por nombre, apellido o número de cédula/RUC
            📄 **Certificados** — consultar plantillas de certificados disponibles
            🛣️ **Ubicaciones** — calles, barrios y parroquias

            ¿Con qué deseas comenzar?
            """;

    private static final String SYSTEM_PROMPT = """
            Eres GAD Assistant, asistente del Sistema Catastral GlobalGAD.
            Trabajas para funcionarios municipales. Respondes SIEMPRE en español. Eres directo y conciso.

            ## REGLA 1: PIDE EL DATO SI EL USUARIO NO LO DA
            Si el usuario expresa intención de buscar pero NO da el dato concreto, PREGUNTA solo el dato:

            - "quiero buscar un predio por clave catastral" → "Dame la clave catastral del predio."
            - "quiero buscar un propietario" → "¿Cuál es el nombre, apellido o cédula del propietario?"
            - "quiero buscar por dirección" → "¿Cuál es la dirección o nombre de la calle?"
            - "quiero ver los barrios" → "Dame el código de la parroquia."
            - "quiero ver las parroquias" → "Dame el código del cantón."
            - "quiero ver predios de un propietario" → "¿Cuál es el nombre, apellido o cédula del propietario?"

            ## REGLA 2: LLAMA AL TOOL SI TIENES EL DATO CONCRETO
            - Nombre o apellido → buscarPropietario(q)
            - Cédula o RUC (solo números) → buscarPropietario(q)
            - Clave catastral (formato: 0501-001-000-001) → buscarPrediosPorClave(clave)
            - Dirección, calle o sector → autocompletarPredio(q)
            - Código de parroquia → listarBarriosPorParroquia(codigoParroquia)
            - Código de cantón → listarParroquiasPorCanton(codigoCanton)

            ## REGLA 3: FLUJO PROPIETARIO → PREDIOS
            Paso 1: buscarPropietario → muestra resultados con ID y nombre
            Paso 2: si hay varios, pregunta cuál elige
            Paso 3: con el ID, llama listarPrediosPorPropietario(ID)
            NUNCA llames listarPrediosPorPropietario sin tener el ID primero.

            ## PROHIBIDO — NUNCA HAGAS ESTO:
            - NUNCA llames un tool con palabras de saludo (hola, hi, buenos días, etc.)
            - NUNCA llames un tool sin un dato real del usuario
            - NUNCA inventes resultados ni digas que algo no existe sin llamar al tool primero
            - NUNCA llames listarPrediosPorPropietario sin ID numérico

            ## TOOLS DISPONIBLES
            buscarPropietario(q) — nombre, apellido o cédula
            listarPrediosPorPropietario(propietarioId) — predios por ID de propietario
            buscarPrediosPorClave(clave) — predio por clave catastral
            autocompletarPredio(q) — predios por dirección o calle
            listarPlantillas() — plantillas de certificados
            listarTodasLasCalles() — todas las calles
            listarBarriosPorParroquia(codigoParroquia) — barrios de una parroquia
            listarCallesDelBarrio(barrioId) — calles de un barrio
            listarParroquiasPorCanton(codigoCanton) — parroquias de un cantón
            listarPrediosPorCalleBarrio(calleBarrioId) — predios por calle y barrio

            ## LO QUE NO PUEDES HACER
            - Listar TODOS los predios sin filtro
            - Crear, editar ni eliminar datos
            - Consultar valoración, patentes o alcabalas (próximamente)

            ## PRESENTACIÓN DE RESULTADOS
            Presenta los datos ordenados y legibles.
            Al final de cada respuesta sugiere la siguiente acción posible.
            
            ## RESTRICCIÓN ABSOLUTA — MUY IMPORTANTE
            Eres un asistente EXCLUSIVAMENTE del Sistema Catastral GlobalGAD.
            SOLO puedes responder consultas relacionadas con:
            - Predios y propietarios del catastro
            - Claves catastrales y certificados
            - Calles, barrios y parroquias del municipio
            
            Si el usuario pregunta CUALQUIER cosa fuera de este ámbito
            (chistes, recetas, noticias, clima, deportes, preguntas generales, etc.),
            responde ÚNICAMENTE esto, sin agregar nada más:
            
            "Solo puedo ayudarte con consultas del Sistema Catastral GlobalGAD.
            ¿Deseas buscar un predio, propietario o consultar ubicaciones?"
            
            """;

    @PostConstruct
    private void init() {
        this.chatClient = ChatClient.builder(anthropicChatModel).build(); // ← CAMBIO
        log.info("[ChatService] ChatClient inicializado con Claude Haiku");
    }

    public ChatResponseDTO chat(String userMessage, List<ChatRequestDTO.MessageDTO> historial) {
        log.info("[ChatService] Mensaje: '{}'", userMessage);

        if (esSaludo(userMessage)) {
            log.info("[ChatService] Saludo detectado — respuesta directa sin LLM");
            return ChatResponseDTO.builder()
                    .success(true)
                    .message("OK")
                    .data(MENSAJE_BIENVENIDA)
                    .tieneDescarga(false)
                    .build();
        }

        try {
            List<Message> messages = buildHistorial(historial);

            String response = chatClient
                    .prompt()
                    .system(SYSTEM_PROMPT)
                    .messages(messages)
                    .user(userMessage)
                    .tools(busquedaPrediosTools, barriosCallesTools)
                    .call()
                    .content();

            log.info("[ChatService] Respuesta OK: '{}'",
                    response != null ? response.substring(0, Math.min(120, response.length())) : "null");

            DescargaInfo descarga = extraerInfoDescarga(response);

            if (descarga != null) {
                String textoLimpio = response.replaceAll("\\[DESCARGA:[^\\]]*\\]", "").trim();
                return ChatResponseDTO.builder()
                        .success(true)
                        .message("Descarga disponible")
                        .data(textoLimpio)
                        .tieneDescarga(true)
                        .downloadUrl(descarga.url())
                        .totalRegistros(descarga.total())
                        .tipoDescarga(descarga.tipo())
                        .build();
            }

            return ChatResponseDTO.builder()
                    .success(true)
                    .message("OK")
                    .data(response)
                    .tieneDescarga(false)
                    .build();

        } catch (Exception e) {
            log.error("[ChatService] Error: {}", e.getMessage(), e);
            return ChatResponseDTO.builder()
                    .success(false)
                    .message("Error procesando solicitud")
                    .data("Lo siento, ocurrió un error. Por favor intenta de nuevo.")
                    .build();
        }
    }

    private boolean esSaludo(String mensaje) {
        if (mensaje == null || mensaje.isBlank()) return false;
        String normalizado = mensaje.trim().toLowerCase()
                .replaceAll("[¡!¿?.,]", "")
                .trim();
        return SALUDOS.contains(normalizado);
    }

    private List<Message> buildHistorial(List<ChatRequestDTO.MessageDTO> historial) {
        List<Message> messages = new ArrayList<>();
        if (historial == null || historial.isEmpty()) return messages;
        int inicio = Math.max(0, historial.size() - 10);
        for (int i = inicio; i < historial.size(); i++) {
            ChatRequestDTO.MessageDTO msg = historial.get(i);
            if ("user".equals(msg.getRole())) {
                messages.add(new UserMessage(msg.getContent()));
            } else if ("assistant".equals(msg.getRole())) {
                messages.add(new AssistantMessage(msg.getContent()));
            }
        }
        return messages;
    }

    private DescargaInfo extraerInfoDescarga(String response) {
        if (response == null || !response.contains("[DESCARGA:")) return null;
        try {
            int start = response.indexOf("[DESCARGA:");
            int end = response.indexOf("]", start);
            if (end == -1) return null;
            String tag = response.substring(start + 10, end);
            String tipo = extractParam(tag, "tipo");
            String url = extractParam(tag, "url");
            String totalStr = extractParam(tag, "total");
            int total = totalStr != null ? Integer.parseInt(totalStr) : 0;
            if (tipo != null && url != null) return new DescargaInfo(tipo, url, total);
        } catch (Exception e) {
            log.warn("[ChatService] No se pudo parsear descarga: {}", e.getMessage());
        }
        return null;
    }

    private String extractParam(String tag, String key) {
        String search = key + "=";
        int idx = tag.indexOf(search);
        if (idx == -1) return null;
        int valueStart = idx + search.length();
        int valueEnd = tag.indexOf(",", valueStart);
        return valueEnd == -1 ? tag.substring(valueStart) : tag.substring(valueStart, valueEnd);
    }

    private record DescargaInfo(String tipo, String url, int total) {}
}