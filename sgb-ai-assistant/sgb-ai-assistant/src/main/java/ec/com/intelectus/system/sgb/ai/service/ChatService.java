package ec.com.intelectus.system.sgb.ai.service;

import ec.com.intelectus.system.sgb.ai.dto.ChatRequestDTO;
import ec.com.intelectus.system.sgb.ai.dto.ChatResponseDTO;
import ec.com.intelectus.system.sgb.ai.tools.catastro.PredioInfoTools;
import ec.com.intelectus.system.sgb.ai.tools.catastro.certificados.BusquedaPrediosTools;
import ec.com.intelectus.system.sgb.ai.tools.catastro.certificados.GeometriaTools;
import ec.com.intelectus.system.sgb.ai.tools.catastro.configuraciones.BarriosCallesTools;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

    private final AnthropicChatModel anthropicChatModel;
    private final BusquedaPrediosTools busquedaPrediosTools;
    private final BarriosCallesTools barriosCallesTools;
    private final GeometriaTools geometriaTools;
    private final PredioInfoTools predioInfoTools;
    private final CatastroQueryService catastroQueryService;

    /** Poner en false para probar el mapa sin gastar tokens de Claude */
    @Value("${globalgad.ai.claude-enabled:true}")
    private boolean claudeEnabled;

    private ChatClient chatClient;

    // Detecta claves catastrales en el mensaje: formato XXXX-XXX-XXX-XXX o solo dígitos (15-17)
    private static final Pattern PATTERN_CLAVE = Pattern.compile(
            "\\b(\\d{4}[- ]?\\d{3}[- ]?\\d{3}[- ]?\\d{3}|\\d{15,17})\\b"
    );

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
            - Si el usuario da una clave catastral específica (ej: 0501-001-000-001) DEBES usar `obtenerDetallePredio(clave)` para ubicarla en el mapa.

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
            obtenerDetallePredio(clave) — obtiene geometría (GeoJSON) para ubicar en el mapa.

            ## LO QUE NO PUEDES HACER
            - Listar TODOS los predios sin filtro
            - Crear, editar ni eliminar datos
            - Consultar valoración, patentes o alcabalas (próximamente)

            ## PRESENTACIÓN DE RESULTADOS
            Presenta los datos ordenados y legibles.
            Al final de cada respuesta sugiere la siguiente acción posible.

            ## REGLA ESPECIAL: GEOMETRÍA DEL MAPA
            Si usas el tool `obtenerDetallePredio`, el sistema capturará automáticamente la ubicación para el mapa. 
            NUNCA muestres las coordenadas crudas, el GeoJSON, ni bloques extensos de números en el chat.
            Limítate a confirmar que has ubicado el predio y ofrece información útil de forma amigable.
            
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
        if (claudeEnabled) {
            this.chatClient = ChatClient.builder(anthropicChatModel).build();
            log.info("[ChatService] ChatClient inicializado con Claude Haiku");
        } else {
            log.info("[ChatService] Claude DESHABILITADO (globalgad.ai.claude-enabled=false) — modo regla-directa activo");
        }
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

        // Modo sin Claude: reglas directas + herramientas (para probar mapa sin gastar tokens)
        if (!claudeEnabled) {
            return procesarSinClaude(userMessage);
        }

        try {
            List<Message> messages = buildHistorial(historial);

            String response = chatClient
                    .prompt()
                    .system(SYSTEM_PROMPT)
                    .messages(messages)
                    .user(userMessage)
                    .tools(busquedaPrediosTools, barriosCallesTools, geometriaTools)
                    .call()
                    .content();

            // Recuperamos la geometría (ThreadLocal primero)
            String capturedGeometry = GeometriaTools.lastGeometry.get();

            if (capturedGeometry == null) {
                log.info("[ChatService] ThreadLocal vacío, probando fallback global...");
                capturedGeometry = GeometriaTools.lastGlobalGeo;
            }

            // Fallback extra: si Claude no llamó obtenerDetallePredio pero el usuario dio una clave, la llamamos nosotros
            if (capturedGeometry == null) {
                String claveFallback = detectarClave(userMessage);
                if (claveFallback != null) {
                    log.info("[ChatService] Claude no obtuvo geometría — fallback auto para clave: {}", claveFallback);
                    geometriaTools.obtenerDetallePredio(claveFallback);
                    capturedGeometry = GeometriaTools.lastGlobalGeo;
                }
            }

            GeometriaTools.lastGeometry.remove();

            log.info("[ChatService] Respuesta OK: '{}'",
                    response != null ? response.substring(0, Math.min(120, response.length())) : "null");

            DescargaInfo descarga = extraerInfoDescarga(response);

            if (descarga != null) {
                String textoLimpio = response.replaceAll("\\[DESCARGA:[^\\]]*\\]", "").trim();
                return ChatResponseDTO.builder()
                        .success(true)
                        .message("Descarga disponible")
                        .data(textoLimpio)
                        .geometry(capturedGeometry) // Agregamos la geometría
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
                    .geometry(capturedGeometry) // Agregamos la geometría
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

    /**
     * Extrae la primera clave catastral encontrada en el mensaje.
     * Soporta formato con guiones (0501-001-000-001) o solo dígitos (15015041001001000).
     */
    private String detectarClave(String mensaje) {
        if (mensaje == null) return null;
        Matcher m = PATTERN_CLAVE.matcher(mensaje);
        return m.find() ? m.group(1) : null;
    }

    /**
     * Modo sin Claude: detecta intención del usuario con reglas y llama las herramientas directamente.
     * Activo cuando globalgad.ai.claude-enabled=false.
     */
    private ChatResponseDTO procesarSinClaude(String userMessage) {
        log.info("[ChatService][NoLLM] Procesando: '{}'", userMessage);
        String lower = userMessage.toLowerCase();

        // 1. Detectar clave catastral → info completa + mapa
        String clave = detectarClave(userMessage);
        if (clave != null) {
            log.info("[ChatService][NoLLM] Clave catastral detectada: '{}'", clave);
            try {
                GeometriaTools.lastGeometry.remove();
                GeometriaTools.lastGlobalGeo = null;

                String info = predioInfoTools.obtenerInfoPredioPorClave(clave);
                geometriaTools.obtenerDetallePredio(clave);
                String geo = GeometriaTools.lastGlobalGeo;

                String texto = geo != null
                        ? "📍 Predio ubicado en el mapa.\n\n" + info
                        : info;

                return ChatResponseDTO.builder()
                        .success(true).message("OK")
                        .data(texto).geometry(geo).tieneDescarga(false)
                        .build();
            } catch (Exception e) {
                log.error("[ChatService][NoLLM] Error obteniendo predio {}: {}", clave, e.getMessage());
                return ChatResponseDTO.builder()
                        .success(false).message("Error")
                        .data("Error al consultar el predio " + clave + ". Verifica que el servicio catastral esté activo.")
                        .tieneDescarga(false).build();
            }
        }

        // 2. Detectar consulta de predios del municipio / GAD
        if (lower.matches(".*(predios? del municipio|predios? del gad|predios? municipales?|bienes del municipio|bienes municipales?|propiedades del municipio|pertenecen al municipio|municipio tiene predios?|predios? que tiene el municipio).*")
                || lower.equals("municipio") || lower.equals("predios municipio") || lower.equals("gad")) {
            log.info("[ChatService][NoLLM] Consulta predios del Municipio");
            try {
                PredioInfoTools.MunicipioResult mr = predioInfoTools.buscarClavesPrediosMunicipio();

                if (mr.nombrePropietario() == null) {
                    return ChatResponseDTO.builder().success(true).message("OK")
                            .data("No se encontró al Municipio de Tena como propietario en el sistema catastral.")
                            .tieneDescarga(false).build();
                }

                // Cargar geometrías (máx 60 predios para no sobrecargar)
                String featureCollection = cargarGeometriasComoFeatureCollection(mr.claves(), 60);

                StringBuilder texto = new StringBuilder();
                texto.append("🏛️ **").append(mr.nombrePropietario()).append("**\n");
                texto.append("📋 RUC: **").append(mr.ruc()).append("**\n");
                texto.append("🏠 Total predios: **").append(mr.claves().size()).append("**");
                if (mr.claves().size() > 60) texto.append(" (mostrando 60 en mapa)");
                texto.append("\n\n");
                if (featureCollection != null) {
                    texto.append("📍 Predios pintados en el mapa.\n\n");
                }
                texto.append("**Claves catastrales:**\n");
                for (String claveItem : mr.claves()) {
                    texto.append("• ").append(claveItem).append("\n");
                }
                texto.append("\nEscribe cualquier clave para ver su ficha detallada.");

                return ChatResponseDTO.builder()
                        .success(true).message("OK")
                        .data(texto.toString())
                        .geometry(featureCollection)
                        .tieneDescarga(true)
                        .downloadUrl("/ai/exportar/municipio?ruc=" + mr.ruc())
                        .totalRegistros(mr.claves().size())
                        .tipoDescarga("excel")
                        .build();

            } catch (Exception e) {
                log.error("[ChatService][NoLLM] Error predios municipio: {}", e.getMessage());
            }
        }

        // 2.5 Consultas avanzadas directas a la BD catastral
        // — Por calle
        if (lower.matches(".*(predios?|inmuebles?|lotes?).*(calle|avenida|pasaje|vía|via).*")
                || lower.matches(".*(calle|avenida|pasaje|vía|via)\\s+\\S.*")) {
            String calle = extraerDespuesDePalabra(lower, new String[]{"calle", "avenida", "pasaje", "vía", "via"});
            if (calle != null && calle.length() > 2) {
                log.info("[ChatService][DB] Calle: '{}'", calle);
                try {
                    List<CatastroQueryService.PredioResumen> resultados = catastroQueryService.buscarPorCalle(calle);
                    return construirRespuestaConsulta(resultados,
                            "🛣️ Predios en la calle **" + calle.toUpperCase() + "**",
                            "calle " + calle);
                } catch (Exception e) {
                    log.error("[ChatService][DB] Error calle: {}", e.getMessage());
                }
            }
        }

        // — Por rango de avalúo / valoración
        if (lower.matches(".*(valora|avalú|avalua|precio|dólar|dollar|usd|avaluo).*")
                && lower.matches(".*\\d+.*")) {
            BigDecimal[] rango = extraerRango(lower);
            if (rango != null) {
                log.info("[ChatService][DB] Avalúo entre {} y {}", rango[0], rango[1]);
                try {
                    List<CatastroQueryService.PredioResumen> resultados = catastroQueryService.buscarPorRangoAvaluo(rango[0], rango[1]);
                    return construirRespuestaConsulta(resultados,
                            "💰 Predios con avalúo entre **$" + rango[0].toPlainString() + "** y **$" + rango[1].toPlainString() + "**",
                            "avaluo_" + rango[0] + "_" + rango[1]);
                } catch (Exception e) {
                    log.error("[ChatService][DB] Error avalúo: {}", e.getMessage());
                }
            }
        }

        // — Por rango de área de terreno
        if (lower.matches(".*(área|area|superficie).*(terreno|lote|predio).*\\d.*")
                || lower.matches(".*(terreno|lote|predio).*(área|area|superficie).*\\d.*")
                || lower.matches(".*(predios?|lotes?).*(m2|m²|metros?).*\\d.*")) {
            BigDecimal[] rango = extraerRango(lower);
            if (rango != null) {
                log.info("[ChatService][DB] Área terreno entre {} y {} m²", rango[0], rango[1]);
                try {
                    List<CatastroQueryService.PredioResumen> resultados = catastroQueryService.buscarPorAreaTerreno(rango[0], rango[1]);
                    return construirRespuestaConsulta(resultados,
                            "📐 Predios con área de terreno entre **" + rango[0].toPlainString() + " m²** y **" + rango[1].toPlainString() + " m²**",
                            "area_" + rango[0] + "_" + rango[1]);
                } catch (Exception e) {
                    log.error("[ChatService][DB] Error área: {}", e.getMessage());
                }
            }
        }

        // — Sin construcción
        if (lower.matches(".*(sin construcci|sin edificaci|no (tienen?|tiene) construcci|predios? vac|lotes? vac).*")) {
            log.info("[ChatService][DB] Predios sin construcción");
            try {
                List<CatastroQueryService.PredioResumen> resultados = catastroQueryService.buscarSinConstruccion();
                return construirRespuestaConsulta(resultados,
                        "🏗️ Predios **sin construcción** registrada", "sin_construccion");
            } catch (Exception e) {
                log.error("[ChatService][DB] Error sin construcción: {}", e.getMessage());
            }
        }

        // — Por barrio/sector
        if (lower.matches(".*(predios?|inmuebles?).*(barrio|sector|zona)\\s+\\S.*")
                || lower.matches(".*(barrio|sector|zona)\\s+\\S.*(predios?|inmuebles?).*")) {
            String barrio = extraerDespuesDePalabra(lower, new String[]{"barrio", "sector", "zona"});
            if (barrio != null && barrio.length() > 2) {
                log.info("[ChatService][DB] Barrio: '{}'", barrio);
                try {
                    List<CatastroQueryService.PredioResumen> resultados = catastroQueryService.buscarPorBarrio(barrio);
                    return construirRespuestaConsulta(resultados,
                            "🏘️ Predios en el barrio/sector **" + barrio.toUpperCase() + "**",
                            "barrio_" + barrio);
                } catch (Exception e) {
                    log.error("[ChatService][DB] Error barrio: {}", e.getMessage());
                }
            }
        }

        // — Resumen general del catastro
        if (lower.matches(".*(resumen|estadística|estadistica|cuantos predios|cuántos predios|total predios|total de predios|datos generales|panorama|overview).*")) {
            try {
                CatastroQueryService.ResumenCatastro r = catastroQueryService.obtenerResumen();
                String texto = "📊 **Resumen del Catastro Municipal — Tena**\n\n" +
                        "🏠 Total predios activos: **" + String.format("%,d", r.totalPredios()) + "**\n" +
                        "  • Urbanos: **" + String.format("%,d", r.prediosUrbanos()) + "**  |  Rurales: **" + String.format("%,d", r.prediosRurales()) + "**\n\n" +
                        "💧 Cuentas de agua activas: **" + String.format("%,d", r.cuentasAgua()) + "**\n" +
                        "🏪 Establecimientos económicos activos: **" + String.format("%,d", r.establecimientosActivos()) + "**\n\n" +
                        "💰 Predios con deuda pendiente: **" + String.format("%,d", r.prediosConDeuda()) + "**\n" +
                        "  • Deuda total: **$" + String.format("%,.2f", r.deudaTotal()) + "**\n" +
                        "💧 Predios con deuda de agua: **" + String.format("%,d", r.prediosDeudaAgua()) + "**\n" +
                        "  • Deuda agua total: **$" + String.format("%,.2f", r.deudaAgua()) + "**\n\n" +
                        "Puedes consultar: _predios con deuda_, _predios sin agua_, _predios con negocio_, _predios morosos_, etc.";
                return ChatResponseDTO.builder().success(true).message("OK").data(texto).tieneDescarga(false).build();
            } catch (Exception e) { log.error("[ChatService][DB] Error resumen: {}", e.getMessage()); }
        }

        // — Predios con deuda de agua
        if (lower.matches(".*(deuda.*(agua|potable)|agua.*(deuda|deben|moroso)|predios?.*(deben agua|deuda agua|agua pendiente)).*")) {
            try {
                var r = catastroQueryService.buscarPrediosConDeudaAgua();
                return construirRespuestaConsultaInfo(r, "💧 Predios con **deuda de agua potable**");
            } catch (Exception e) { log.error("[ChatService][DB] Error deuda agua: {}", e.getMessage()); }
        }

        // — Predios con deuda predial
        if (lower.matches(".*(deuda.*(predial|impuesto)|impuesto.*(deuda|deben|pendiente)|predios?.*(deben impuesto|deuda predial)).*")) {
            try {
                var r = catastroQueryService.buscarPrediosConDeudaPredial();
                return construirRespuestaConsultaInfo(r, "🏠 Predios con **deuda de impuesto predial**");
            } catch (Exception e) { log.error("[ChatService][DB] Error deuda predial: {}", e.getMessage()); }
        }

        // — Predios con deuda vencida / morosos
        if (lower.matches(".*(deuda vencida|en mora|morosos?|vencidos?|predios?.*(vencidos?|mora)|coactiva).*")) {
            try {
                var r = catastroQueryService.buscarPrediosConDeudaVencida();
                return construirRespuestaConsultaInfo(r, "⚠️ Predios con **deuda vencida** (en mora)");
            } catch (Exception e) { log.error("[ChatService][DB] Error deuda vencida: {}", e.getMessage()); }
        }

        // — Predios con deuda mayor a X
        if (lower.matches(".*(deuda.*(mayor|superior|más de|mas de)|mayor.*(deuda|deben)).*\\d.*")) {
            BigDecimal[] rango = extraerRango(lower);
            BigDecimal monto = rango != null ? rango[0] : null;
            if (monto == null) {
                Matcher mn = Pattern.compile("(\\d[\\d.,]*)").matcher(lower);
                if (mn.find()) try { monto = new BigDecimal(mn.group(1).replace(",","")); } catch (Exception ignored) {}
            }
            if (monto != null) {
                try {
                    var r = catastroQueryService.buscarPrediosConDeudaMayorA(monto);
                    return construirRespuestaConsultaInfo(r, "💰 Predios con deuda **mayor a $" + String.format("%,.2f", monto) + "**");
                } catch (Exception e) { log.error("[ChatService][DB] Error deuda mayor: {}", e.getMessage()); }
            }
        }

        // — Predios con cualquier deuda pendiente
        if (lower.matches(".*(predios?.*(con deuda|tienen deuda|deben|morosos?|pendiente de pago|deudores?)|deudas? predios?|deuda pendiente).*")) {
            try {
                var r = catastroQueryService.buscarPrediosConDeuda();
                return construirRespuestaConsultaInfo(r, "💰 Predios con **deuda pendiente**");
            } catch (Exception e) { log.error("[ChatService][DB] Error deuda: {}", e.getMessage()); }
        }

        // — Predios con agua potable activa
        if (lower.matches(".*(predios?.*(con agua|tienen agua|agua activa|servicio agua)|agua potable.*(predios?|tienen)).*")
                && !lower.contains("sin agua") && !lower.contains("suspendid")) {
            try {
                var r = catastroQueryService.buscarPrediosConAgua();
                return construirRespuestaConsultaInfo(r, "💧 Predios **con servicio de agua potable activo**");
            } catch (Exception e) { log.error("[ChatService][DB] Error con agua: {}", e.getMessage()); }
        }

        // — Predios sin agua potable
        if (lower.matches(".*(predios?.*(sin agua|no tienen agua|carecen agua|falta agua)|sin servicio de agua).*")) {
            try {
                var r = catastroQueryService.buscarPrediosSinAgua();
                return construirRespuestaConsulta(r, "🚱 Predios **sin servicio de agua potable**", "sin_agua");
            } catch (Exception e) { log.error("[ChatService][DB] Error sin agua: {}", e.getMessage()); }
        }

        // — Predios con agua suspendida
        if (lower.matches(".*(agua.*(suspendid|cortad)|suspendid.*(agua|servicio)|predios?.*(suspendid|cortad)).*")) {
            try {
                var r = catastroQueryService.buscarPrediosConAguaSuspendida();
                return construirRespuestaConsultaInfo(r, "🔴 Predios con **agua suspendida**");
            } catch (Exception e) { log.error("[ChatService][DB] Error agua suspendida: {}", e.getMessage()); }
        }

        // — Predios con negocio por nombre
        if (lower.matches(".*(negocio|establecimiento|comercio|empresa|local).*(llamado|nombre|que se llama|\\bcomo\\b).*")) {
            String nombre = extraerDespuesDePalabra(lower, new String[]{"llamado","nombre","llama","como"});
            if (nombre != null && nombre.length() > 2) {
                try {
                    var r = catastroQueryService.buscarPrediosPorNombreNegocio(nombre);
                    return construirRespuestaConsultaInfo(r, "🏪 Predios con negocio **\"" + nombre.toUpperCase() + "\"**");
                } catch (Exception e) { log.error("[ChatService][DB] Error negocio nombre: {}", e.getMessage()); }
            }
        }

        // — Predios con actividades económicas / negocios
        if (lower.matches(".*(predios?.*(con negocio|con actividad|comerciales?|con patente|tienen negocio|tienen local)|negocios? predios?|locales? comerciales?).*")) {
            try {
                var r = catastroQueryService.buscarPrediosConNegocio();
                return construirRespuestaConsultaInfo(r, "🏪 Predios con **actividades económicas activas**");
            } catch (Exception e) { log.error("[ChatService][DB] Error negocios: {}", e.getMessage()); }
        }

        // — Predios con contribución especial de mejoras
        if (lower.matches(".*(mejoras?|contribucion mejoras?|obra municipal|predios?.*(obra|mejora)).*")) {
            try {
                var r = catastroQueryService.buscarPrediosConMejoras();
                return construirRespuestaConsultaInfo(r, "🏗️ Predios con **contribución especial de mejoras**");
            } catch (Exception e) { log.error("[ChatService][DB] Error mejoras: {}", e.getMessage()); }
        }

        // — Predios con IRM
        if (lower.matches(".*(irm|informe de regulacion|informe regulacion|predios?.*(regulacion|irm)).*")) {
            try {
                var r = catastroQueryService.buscarPrediosConIRM();
                return construirRespuestaConsultaInfo(r, "📋 Predios con **IRM generado**");
            } catch (Exception e) { log.error("[ChatService][DB] Error IRM: {}", e.getMessage()); }
        }

        // — Predios con transferencia de dominio / alcabalas
        if (lower.matches(".*(transferencia|alcabala|plusvalia|cambio de dominio|vendidos?|compra.?venta).*")) {
            try {
                var r = catastroQueryService.buscarPrediosConTransferencia();
                return construirRespuestaConsultaInfo(r, "🔄 Predios con **transferencia de dominio** registrada");
            } catch (Exception e) { log.error("[ChatService][DB] Error transferencias: {}", e.getMessage()); }
        }

        // 3. Detectar cédula/RUC (10 o 13 dígitos) + keyword de predios → listar predios del propietario
        Matcher mId = Pattern.compile("\\b(\\d{10}|\\d{13})\\b").matcher(userMessage);
        if (mId.find() && lower.matches(".*(predios|propiedades|predio|propietario|dueño).*")) {
            String identificacion = mId.group(1);
            log.info("[ChatService][NoLLM] Identificación para predios: '{}'", identificacion);
            String resultado = predioInfoTools.buscarPrediosPorIdentificacion(identificacion);
            return ChatResponseDTO.builder()
                    .success(true).message("OK")
                    .data(resultado).tieneDescarga(false).build();
        }

        // 3. Detectar búsqueda de propietario por nombre/cédula/RUC
        if (lower.matches(".*(propietario|propietaria|dueño|dueña|busca|buscar|buscarme).*")) {
            String termino = userMessage
                    .replaceAll("(?i)\\b(busca|buscar|buscarme|muéstrame|muestrame|quiero|ver|dame|el|la|del|de|los|las|propietario|propietaria|dueño|dueña|con|nombre|apellido|cédula|cedula|ruc|número|numero|por|a|me|un|una|al)\\b", " ")
                    .replaceAll("\\s{2,}", " ").trim();
            if (termino.length() > 2) {
                log.info("[ChatService][NoLLM] Búsqueda propietario: '{}'", termino);
                String resultado = predioInfoTools.buscarPropietarios(termino);
                return ChatResponseDTO.builder()
                        .success(true).message("OK")
                        .data(resultado).tieneDescarga(false).build();
            }
        }

        // 4. Fallback
        return ChatResponseDTO.builder()
                .success(true).message("OK")
                .data("""
                        ¿Qué deseas consultar? Algunos ejemplos:

                        🔍 **Por predio:** escribe la clave catastral (ej: 15015041001001000)
                        🛣️ **Por calle:** "predios de la calle 15 de noviembre"
                        🏘️ **Por barrio:** "predios del barrio el calvario"
                        💰 **Por avalúo:** "predios valorados entre 5000 y 20000"
                        📐 **Por área:** "predios con área entre 100 y 500 m2"

                        📊 **Resumen catastral:** "dame el resumen del catastro"
                        💸 **Deudas:** "predios con deuda" / "predios morosos" / "deuda de agua"
                        💧 **Agua:** "predios sin agua" / "predios con agua suspendida"
                        🏪 **Negocios:** "predios con actividad económica"
                        🔄 **Transferencias:** "predios con alcabala"
                        🏗️ **Mejoras:** "predios con contribución de mejoras"
                        🏛️ **Municipio:** "predios del municipio"
                        """)
                .tieneDescarga(false).build();
    }

    /**
     * Genera un CSV con todos los predios del municipio identificado por RUC.
     * Incluye BOM UTF-8 para que Excel lo abra correctamente.
     */
    public byte[] exportarPrediosMunicipioCsv(String ruc) {
        List<String> claves = predioInfoTools.getClavesParaExport(ruc);
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append("Clave Catastral,Nombre,Dirección,Propietario,Cédula/RUC,Área Terreno (m²),Área Construcción (m²),Dominio\n");
        for (String clave : claves) {
            String[] campos = predioInfoTools.obtenerCamposParaExport(clave);
            for (int i = 0; i < campos.length; i++) {
                if (i > 0) csv.append(",");
                csv.append("\"").append(campos[i].replace("\"", "\"\"")).append("\"");
            }
            csv.append("\n");
        }
        return csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    // ══════════════════════════════════════════════════════
    //  Helpers para consultas avanzadas a la BD
    // ══════════════════════════════════════════════════════

    /**
     * Extrae el texto que sigue a la primera de las palabras clave encontradas,
     * limpiando stopwords de cierre (predios, todos, que, con, ...).
     */
    private String extraerDespuesDePalabra(String lower, String[] palabrasClave) {
        for (String palabra : palabrasClave) {
            int idx = lower.indexOf(palabra);
            if (idx >= 0) {
                String resto = lower.substring(idx + palabra.length()).trim();
                // Quitar stopwords al final
                resto = resto.replaceAll("(?i)\\s*(predios?|todos|lista|que|con|y|de|del|los|las|\\.).*", "").trim();
                if (!resto.isBlank()) return resto;
            }
        }
        return null;
    }

    /**
     * Extrae dos números del mensaje para formar un rango [min, max].
     * Soporta: "entre X y Y", "de X a Y", "X y Y", "mayor a X" (→ [X, 9999999]),
     * "menor a X" (→ [0, X]).
     */
    private BigDecimal[] extraerRango(String lower) {
        // Caso: entre X y Y  /  de X a Y  /  X y Y
        Matcher m = Pattern.compile("(\\d[\\d.,]*)\\s+(?:y|a)\\s+(\\d[\\d.,]*)").matcher(lower);
        if (m.find()) {
            try {
                BigDecimal min = new BigDecimal(m.group(1).replace(",", ""));
                BigDecimal max = new BigDecimal(m.group(2).replace(",", ""));
                if (min.compareTo(max) > 0) { BigDecimal tmp = min; min = max; max = tmp; }
                return new BigDecimal[]{min, max};
            } catch (NumberFormatException ignored) {}
        }
        // Caso: mayor a X / más de X
        Matcher mMayor = Pattern.compile("(?:mayor|más|mas)\\s+(?:a|de)?\\s*(\\d[\\d.,]*)").matcher(lower);
        if (mMayor.find()) {
            try {
                return new BigDecimal[]{new BigDecimal(mMayor.group(1).replace(",", "")), new BigDecimal("99999999")};
            } catch (NumberFormatException ignored) {}
        }
        // Caso: menor a X / menos de X
        Matcher mMenor = Pattern.compile("(?:menor|menos)\\s+(?:a|de)?\\s*(\\d[\\d.,]*)").matcher(lower);
        if (mMenor.find()) {
            try {
                return new BigDecimal[]{BigDecimal.ZERO, new BigDecimal(mMenor.group(1).replace(",", ""))};
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    /** Variante para PredioConInfo (tiene campo extra: deuda, negocio, etc.). */
    private ChatResponseDTO construirRespuestaConsultaInfo(
            List<CatastroQueryService.PredioConInfo> resultados, String titulo) {

        if (resultados.isEmpty()) {
            return ChatResponseDTO.builder().success(true).message("OK")
                    .data(titulo + "\n\n⚠️ No se encontraron predios con esos criterios.")
                    .tieneDescarga(false).build();
        }

        String featureCollection = cargarGeometriasComoFeatureCollection(
                resultados.stream().map(CatastroQueryService.PredioConInfo::clave).toList(), 60);

        StringBuilder texto = new StringBuilder();
        texto.append(titulo).append(" — **").append(resultados.size()).append(" predios**");
        if (resultados.size() > 60) texto.append(" (mostrando 60 en mapa)");
        texto.append("\n\n");
        if (featureCollection != null) texto.append("📍 Predios pintados en el mapa.\n\n");

        int mostrar = Math.min(resultados.size(), 20);
        texto.append("**Primeros ").append(mostrar).append(" resultados:**\n");
        for (int i = 0; i < mostrar; i++) {
            CatastroQueryService.PredioConInfo r = resultados.get(i);
            texto.append("• **").append(r.clave()).append("**");
            if (r.direccion() != null && !r.direccion().isBlank()) texto.append(" — ").append(r.direccion());
            if (r.propietario() != null && !r.propietario().isBlank()) texto.append(" | 👤 ").append(r.propietario());
            if (r.extra() != null && !r.extra().isBlank()) texto.append(" | ").append(r.extra());
            texto.append("\n");
        }
        if (resultados.size() > mostrar)
            texto.append("… y ").append(resultados.size() - mostrar).append(" predios más.\n");
        texto.append("\nEscribe cualquier clave para ver su ficha detallada.");

        return ChatResponseDTO.builder()
                .success(true).message("OK")
                .data(texto.toString())
                .geometry(featureCollection)
                .tieneDescarga(false).build();
    }

    /**
     * Toma la lista de PredioResumen de la BD, carga geometrías y construye la respuesta completa.
     */
    private ChatResponseDTO construirRespuestaConsulta(
            List<CatastroQueryService.PredioResumen> resultados,
            String titulo,
            String contexto) {

        if (resultados.isEmpty()) {
            return ChatResponseDTO.builder().success(true).message("OK")
                    .data(titulo + "\n\n⚠️ No se encontraron predios con esos criterios.")
                    .tieneDescarga(false).build();
        }

        // Cargar geometrías (máx 60)
        String featureCollection = cargarGeometriasComoFeatureCollection(
                resultados.stream().map(CatastroQueryService.PredioResumen::clave).toList(), 60);

        // Construir texto de respuesta
        StringBuilder texto = new StringBuilder();
        texto.append(titulo).append(" — **").append(resultados.size()).append(" predios**");
        if (resultados.size() > 60) texto.append(" (mostrando 60 en mapa)");
        texto.append("\n\n");
        if (featureCollection != null) texto.append("📍 Predios pintados en el mapa.\n\n");

        int mostrar = Math.min(resultados.size(), 20);
        texto.append("**Primeros ").append(mostrar).append(" resultados:**\n");
        for (int i = 0; i < mostrar; i++) {
            CatastroQueryService.PredioResumen r = resultados.get(i);
            texto.append("• **").append(r.clave()).append("**");
            if (r.direccion() != null && !r.direccion().isBlank())
                texto.append(" — ").append(r.direccion());
            if (r.propietario() != null && !r.propietario().isBlank())
                texto.append(" | 👤 ").append(r.propietario());
            if (r.avaluoTotal() != null && r.avaluoTotal().compareTo(BigDecimal.ZERO) > 0)
                texto.append(" | 💰 $").append(String.format("%,.2f", r.avaluoTotal()));
            texto.append("\n");
        }
        if (resultados.size() > mostrar)
            texto.append("… y ").append(resultados.size() - mostrar).append(" predios más.\n");
        texto.append("\nEscribe cualquier clave para ver su ficha detallada.");

        return ChatResponseDTO.builder()
                .success(true).message("OK")
                .data(texto.toString())
                .geometry(featureCollection)
                .tieneDescarga(false)
                .build();
    }

    /**
     * Carga geometrías para una lista de claves y construye un GeoJSON FeatureCollection.
     * Retorna null si no se encontraron geometrías.
     */
    private String cargarGeometriasComoFeatureCollection(List<String> claves, int maxPredios) {
        List<String> geoJsons     = new ArrayList<>();
        List<String> clavesConGeo = new ArrayList<>();
        int limite = Math.min(claves.size(), maxPredios);
        for (int i = 0; i < limite; i++) {
            String claveItem = claves.get(i);
            GeometriaTools.lastGlobalGeo = null;
            try {
                geometriaTools.obtenerDetallePredio(claveItem);
                if (GeometriaTools.lastGlobalGeo != null) {
                    geoJsons.add(GeometriaTools.lastGlobalGeo);
                    clavesConGeo.add(claveItem);
                }
            } catch (Exception ex) {
                log.warn("[ChatService] Sin geometría para {}", claveItem);
            }
        }
        GeometriaTools.lastGlobalGeo = null;
        if (geoJsons.isEmpty()) return null;

        StringBuilder fc = new StringBuilder("{\"type\":\"FeatureCollection\",\"features\":[");
        for (int i = 0; i < geoJsons.size(); i++) {
            if (i > 0) fc.append(",");
            String g   = geoJsons.get(i);
            String kcl = clavesConGeo.get(i).replace("\"", "\\\"");
            if (g.contains("\"type\":\"Feature\"")) {
                fc.append(g.replace("\"properties\":{}", "\"properties\":{\"clave\":\"" + kcl + "\"}"));
            } else {
                fc.append("{\"type\":\"Feature\",\"properties\":{\"clave\":\"").append(kcl)
                  .append("\"},\"geometry\":").append(g).append("}");
            }
        }
        fc.append("]}");
        return fc.toString();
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