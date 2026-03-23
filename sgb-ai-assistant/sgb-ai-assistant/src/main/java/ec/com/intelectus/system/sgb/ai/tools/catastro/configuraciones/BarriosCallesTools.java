package ec.com.intelectus.system.sgb.ai.tools.catastro.configuraciones;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ec.com.intelectus.system.sgb.ai.tools.DownloadContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Slf4j
@Component
public class BarriosCallesTools {

    private static final int MAX_ITEMS_CHAT = 20;

    private final RestClient catastroRestClient;
    private final DownloadContext downloadContext;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public BarriosCallesTools(
            @Qualifier("catastroRestClient") RestClient catastroRestClient,
            DownloadContext downloadContext) {
        this.catastroRestClient = catastroRestClient;
        this.downloadContext = downloadContext;
    }

    @Tool(description = "Lista los barrios registrados en una parroquia dado su código. " +
            "Llama a este tool cuando el usuario pregunte qué barrios hay en una parroquia específica.")
    public String listarBarriosPorParroquia(
            @ToolParam(description = "Código de la parroquia, ej: 0501 o 150150") String codigoParroquia) {
        log.info("[BarriosCallesTools] listarBarriosPorParroquia: {}", codigoParroquia);
        try {
            String raw = catastroRestClient.get()
                    .uri("/configuraciones/barrios-calles/barrios/" + codigoParroquia)
                    .retrieve()
                    .body(String.class);
            return evaluarTamano(raw, "/ai/download/barrios/" + codigoParroquia, "barrios");
        } catch (RestClientException e) {
            log.error("Error listando barrios: {}", e.getMessage());
            return "No se pudo conectar con Catastro.";
        }
    }

    @Tool(description = "Lista todas las calles registradas en el sistema catastral. " +
            "Llama a este tool cuando el usuario diga: calles, todas las calles, listar calles, dame las calles. " +
            "NO necesita ningún parámetro.")
    public String listarTodasLasCalles() {
        log.info("[BarriosCallesTools] listarTodasLasCalles");
        try {
            String raw = catastroRestClient.get()
                    .uri("/configuraciones/barrios-calles/calles")
                    .retrieve()
                    .body(String.class);
            return evaluarTamano(raw, "/ai/download/calles", "calles");
        } catch (RestClientException e) {
            log.error("Error listando calles: {}", e.getMessage());
            return "No se pudo conectar con Catastro.";
        }
    }

    @Tool(description = "Lista las calles asignadas a un barrio específico usando su ID.")
    public String listarCallesDelBarrio(
            @ToolParam(description = "ID numérico del barrio") Integer barrioId) {
        log.info("[BarriosCallesTools] listarCallesDelBarrio: {}", barrioId);
        try {
            return catastroRestClient.get()
                    .uri("/configuraciones/barrios-calles/relaciones/" + barrioId)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException e) {
            log.error("Error listando calles del barrio: {}", e.getMessage());
            return "No se pudo conectar con Catastro.";
        }
    }

    @Tool(description = "Lista los predios relacionados con una relación calle-barrio específica usando su ID.")
    public String listarPrediosPorCalleBarrio(
            @ToolParam(description = "ID numérico de la relación calle-barrio") Long cabId) {
        log.info("[BarriosCallesTools] listarPrediosPorCalleBarrio: {}", cabId);
        try {
            return catastroRestClient.get()
                    .uri("/configuraciones/barrios-calles/relaciones/" + cabId + "/predios")
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException e) {
            log.error("Error listando predios: {}", e.getMessage());
            return "No se pudo conectar con Catastro.";
        }
    }

    @Tool(description = "Lista las parroquias de un cantón dado su código.")
    public String listarParroquiasPorCanton(
            @ToolParam(description = "Código del cantón, ej: 0501 o 1501") String codigoCanton) {
        log.info("[BarriosCallesTools] listarParroquiasPorCanton: {}", codigoCanton);
        try {
            return catastroRestClient.get()
                    .uri("/configuraciones/barrios-calles/parroquias/canton/" + codigoCanton)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException e) {
            log.error("Error listando parroquias: {}", e.getMessage());
            return "No se pudo conectar con Catastro.";
        }
    }

    /**
     * Si hay más de MAX_ITEMS_CHAT registros:
     * - Guarda la info de descarga en el DownloadContext
     * - Retorna solo un mensaje de texto simple para el LLM
     * Si hay pocos registros, retorna los datos directamente.
     */
    private String evaluarTamano(String json, String downloadUrl, String tipo) {
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode data = root.has("data") ? root.get("data") : root;

            if (data.isArray() && data.size() > MAX_ITEMS_CHAT) {
                // Guardar en contexto para que ChatService lo detecte
                downloadContext.setTieneDescarga(true);
                downloadContext.setDownloadUrl(downloadUrl);
                downloadContext.setTotal(data.size());
                downloadContext.setTipo(tipo);

                // Retornar texto simple al LLM — no JSON
                return "Se encontraron " + data.size() + " " + tipo + " en el sistema. " +
                        "La lista es muy extensa para mostrar aquí. " +
                        "Informa al usuario que puede descargar el archivo TXT con todos los registros.";
            }
            return json;
        } catch (Exception e) {
            log.warn("No se pudo evaluar tamaño: {}", e.getMessage());
            return json;
        }
    }
}