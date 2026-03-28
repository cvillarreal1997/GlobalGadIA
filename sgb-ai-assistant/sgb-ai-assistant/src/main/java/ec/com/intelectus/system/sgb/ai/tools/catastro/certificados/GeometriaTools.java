package ec.com.intelectus.system.sgb.ai.tools.catastro.certificados;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
public class GeometriaTools {
    
    // Captura la última geometría para que ChatService la incluya en el DTO
    public static final java.lang.InheritableThreadLocal<java.lang.String> lastGeometry = new java.lang.InheritableThreadLocal<>();
    
    // Fallback: Cache estático por clave catastral
    public static final java.util.Map<java.lang.String, java.lang.String> cacheGeometria = new java.util.concurrent.ConcurrentHashMap<>();

    // Fallback Definitivo: Última geometría global (para entornos single-user/dev)
    public static volatile java.lang.String lastGlobalGeo = null;

    private final RestClient catastroRestClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GeometriaTools(@Qualifier("catastroRestClient") RestClient catastroRestClient) {
        this.catastroRestClient = catastroRestClient;
    }

    @Tool(description = """
            Obtiene la información detallada de un predio incluyendo su geometría (GeoJSON).
            USA este tool cuando ya tengas la clave catastral específica (ej: 0501-001-000-001) 
            y necesites "ubicar" o "pintar" el predio en el mapa.
            RETORNA el detalle completo con el campo geometriaGeoJson para posicionar el mapa.
            """)
    public String obtenerDetallePredio(
            @ToolParam(description = "Clave catastral exacta del predio (ej: 0501-001-000-001)") String clave) {
        log.info("[GeometriaTools] ===== obtenerDetallePredio: '{}' =====", clave);
        try {
            String raw = catastroRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/consultar-geometria/predio/cargar-informacion")
                            .queryParam("claveCatastral", clave)
                            .build())
                    .retrieve()
                    .body(String.class);

            log.info("[GeometriaTools] raw recibido ({} chars): {}",
                    raw != null ? raw.length() : 0,
                    raw != null ? raw.substring(0, Math.min(300, raw.length())) : "NULL");

            // Parsear para extraer solo el GeoJSON
            // Soporta respuesta con wrapper {data: {geometriaGeoJson}} y sin wrapper {geometriaGeoJson}
            String geoJsonOnly = null;
            try {
                JsonNode root = objectMapper.readTree(raw);
                // Si hay wrapper "data", úsalo; si no, busca directamente en root
                JsonNode dataNode = root.has("data") ? root.get("data") : root;
                if (dataNode != null && dataNode.has("geometriaGeoJson")) {
                    JsonNode geoNode = dataNode.get("geometriaGeoJson");
                    if (geoNode.isTextual()) {
                        String txt = geoNode.asText();
                        if (!txt.isEmpty() && !txt.equals("null")) geoJsonOnly = txt;
                    } else if (!geoNode.isNull() && !geoNode.isMissingNode()) {
                        geoJsonOnly = geoNode.toString();
                    }
                }
                log.info("[GeometriaTools] geoJsonOnly extraído: {} chars — preview: {}",
                        geoJsonOnly != null ? geoJsonOnly.length() : 0,
                        geoJsonOnly != null ? geoJsonOnly.substring(0, Math.min(150, geoJsonOnly.length())) : "NULL");
            } catch (Exception e) {
                log.warn("[GeometriaTools] Error extrayendo GeoJSON: {}", e.getMessage());
            }

            // Solo almacenamos la geometría si realmente se extrajo GeoJSON válido
            if (geoJsonOnly != null && !geoJsonOnly.isEmpty()) {
                lastGeometry.set(geoJsonOnly);
                cacheGeometria.put(clave, geoJsonOnly);
                lastGlobalGeo = geoJsonOnly;
                log.info("[GeometriaTools] Geometría capturada para clave: {} ({} chars)", clave, geoJsonOnly.length());
            } else {
                lastGeometry.remove();
                lastGlobalGeo = null;
                log.warn("[GeometriaTools] Predio {} no tiene geometría en la base de datos (geometriaGeoJson nulo o ausente)", clave);
                return "El predio fue encontrado pero no tiene geometría registrada en la base de datos.";
            }

            int length = (raw != null) ? raw.length() : 0;
            return "Información de predio y geometría cargada correctamente. (GEO: " + length + " bytes)";
        } catch (RestClientException e) {
            log.error("Error obteniendo detalle de predio: {}", e.getMessage());
            return "{\"success\":false,\"message\":\"No se pudo cargar la geometría del predio.\"}";
        }
    }
}
