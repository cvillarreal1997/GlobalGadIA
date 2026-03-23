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

@Slf4j
@Component
public class BusquedaPrediosTools {

    private final RestClient catastroRestClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    // Si el resultado supera este umbral, el tool sugiere descarga en vez de listar todo
    private static final int UMBRAL_DESCARGA = 20;

    public BusquedaPrediosTools(@Qualifier("catastroRestClient") RestClient catastroRestClient) {
        this.catastroRestClient = catastroRestClient;
    }

    @Tool(description = """
            Busca propietarios de predios (inmuebles/terrenos) por nombre, apellido o número de cédula/RUC.
            USA cuando el usuario dé: un nombre de persona, un apellido, un número de cédula o RUC.
            RETORNA lista con ID numérico, nombre completo y cédula de cada propietario.
            El ID retornado se usa en listarPrediosPorPropietario para ver los predios de esa persona.
            NO uses este tool si ya tienes el ID numérico del propietario.
            """)
    public String buscarPropietario(
            @ToolParam(description = "Nombre, apellido o número de cédula/RUC del propietario") String q) {
        log.info("[BusquedaTools] buscarPropietario: '{}'", q);
        try {
            String raw = catastroRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/certificados/busqueda/propietarios/autocomplete")
                            .queryParam("q", q)
                            .build())
                    .retrieve()
                    .body(String.class);

            return formatearRespuesta(raw, "propietarios", null);
        } catch (RestClientException e) {
            log.error("Error buscando propietario: {}", e.getMessage());
            return errorCatastro();
        }
    }

    @Tool(description = """
            Lista todos los predios que pertenecen a un propietario dado su ID numérico.
            USA cuando ya tienes el ID del propietario (obtenido de buscarPropietario).
            NUNCA uses este tool sin un ID válido; si no tienes el ID, usa primero buscarPropietario.
            RETORNA lista de predios con: clave catastral, dirección, área terreno, área construcción.
            Si el propietario tiene más de 20 predios, se ofrecerá descarga como archivo TXT.
            """)
    public String listarPrediosPorPropietario(
            @ToolParam(description = "ID numérico del propietario obtenido de buscarPropietario") Integer propietarioId) {
        log.info("[BusquedaTools] listarPrediosPorPropietario: id={}", propietarioId);
        try {
            String raw = catastroRestClient.get()
                    .uri("/certificados/busqueda/propietarios/" + propietarioId + "/predios")
                    .retrieve()
                    .body(String.class);

            return formatearRespuesta(raw, "predios",
                    "/ai/download/predios/propietario/" + propietarioId);
        } catch (RestClientException e) {
            log.error("Error listando predios: {}", e.getMessage());
            return errorCatastro();
        }
    }

    @Tool(description = """
            Busca predios por clave catastral completa o parcial.
            USA cuando el usuario proporcione una clave catastral (ej: 0501-001-000-001).
            RETORNA los predios que coincidan con esa clave con datos de ubicación y áreas.
            NO uses para buscar por nombre de persona; para eso usa buscarPropietario.
            """)
    public String buscarPrediosPorClave(
            @ToolParam(description = "Clave catastral completa o parcial del predio (ej: 0501-001-000-001)") String clave) {
        log.info("[BusquedaTools] buscarPrediosPorClave: '{}'", clave);
        try {
            String raw = catastroRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/certificados/busqueda/predios")
                            .queryParam("clave", clave)
                            .build())
                    .retrieve()
                    .body(String.class);

            return formatearRespuesta(raw, "predios", null);
        } catch (RestClientException e) {
            log.error("Error buscando predios por clave: {}", e.getMessage());
            return errorCatastro();
        }
    }

    @Tool(description = """
            Busca predios por dirección, nombre de calle, barrio o sector (texto libre).
            USA cuando el usuario busque por ubicación: calle, barrio, sector o dirección.
            NO uses cuando el usuario tenga una clave catastral; para eso usa buscarPrediosPorClave.
            RETORNA lista de predios sugeridos ordenados por relevancia.
            """)
    public String autocompletarPredio(
            @ToolParam(description = "Texto de búsqueda: calle, barrio, sector o dirección del predio") String q) {
        log.info("[BusquedaTools] autocompletarPredio: '{}'", q);
        try {
            String raw = catastroRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/certificados/busqueda/predios/autocomplete")
                            .queryParam("q", q)
                            .build())
                    .retrieve()
                    .body(String.class);

            return formatearRespuesta(raw, "predios", null);
        } catch (RestClientException e) {
            log.error("Error autocomplete predio: {}", e.getMessage());
            return errorCatastro();
        }
    }

    @Tool(description = """
            Lista las plantillas disponibles para generación de certificados catastrales.
            USA cuando el usuario pregunte: qué certificados puede generar, qué plantillas hay,
            qué documentos se pueden emitir, opciones de certificados.
            RETORNA lista de plantillas con ID, nombre y descripción de cada tipo de certificado.
            """)
    public String listarPlantillas() {
        log.info("[BusquedaTools] listarPlantillas");
        try {
            return catastroRestClient.get()
                    .uri("/certificados/busqueda/plantillas")
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException e) {
            log.error("Error listando plantillas: {}", e.getMessage());
            return errorCatastro();
        }
    }

    // -------------------------------------------------------------------------
    // Helpers internos
    // -------------------------------------------------------------------------

    /**
     * Formatea la respuesta del catastro para que el modelo pueda interpretarla mejor.
     * Si la lista supera el umbral, agrega un tag de descarga que el ChatService detecta.
     *
     * @param json        respuesta cruda del catastro
     * @param tipo        nombre del tipo de dato (predios, propietarios...)
     * @param downloadUrl URL de descarga disponible (null si no aplica)
     */
    private String formatearRespuesta(String json, String tipo, String downloadUrl) {
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode data = root.has("data") ? root.get("data") : root;
            boolean esArray = data.isArray();
            int total = esArray ? data.size() : 0;

            if (total == 0) {
                return "No se encontraron " + tipo + ". El catastro no retornó resultados para esta búsqueda.";
            }

            // Si supera el umbral y hay URL de descarga, sugerir descarga
            if (total > UMBRAL_DESCARGA && downloadUrl != null) {
                return "Se encontraron " + total + " " + tipo + ". La lista es extensa para mostrar en el chat. " +
                        "Puedes descargarla como archivo TXT. " +
                        "[DESCARGA:tipo=" + tipo + ",total=" + total + ",url=" + downloadUrl + "]";
            }

            // Si supera el umbral pero no hay URL, devolver con aviso
            if (total > UMBRAL_DESCARGA) {
                return "Se encontraron " + total + " " + tipo + ". Mostrando los primeros " + UMBRAL_DESCARGA + ":\n" +
                        json;
            }

            // Lista normal: devolver el JSON tal cual para que el modelo lo formatee
            return "Se encontraron " + total + " " + tipo + ":\n" + json;

        } catch (Exception e) {
            log.warn("Error procesando respuesta del catastro: {}", e.getMessage());
            return json; // fallback: devolver raw
        }
    }

    private String errorCatastro() {
        return """
                {"success":false,"message":"No se pudo conectar con el servicio de Catastro. \
                Verifica que el servicio esté activo y vuelve a intentarlo."}
                """;
    }
}