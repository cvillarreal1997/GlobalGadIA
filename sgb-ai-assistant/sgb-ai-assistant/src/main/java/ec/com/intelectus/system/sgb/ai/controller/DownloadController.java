package ec.com.intelectus.system.sgb.ai.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

@Slf4j
@RestController
@RequestMapping("/ai/download")
public class DownloadController {

    private final RestClient catastroRestClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DownloadController(@Qualifier("catastroRestClient") RestClient catastroRestClient) {
        this.catastroRestClient = catastroRestClient;
    }

    /**
     * Descarga todas las calles como archivo TXT
     * GET /ai/download/calles
     */
    @GetMapping("/calles")
    public ResponseEntity<byte[]> descargarCalles() {
        log.info("GET /ai/download/calles");
        try {
            String raw = catastroRestClient.get()
                    .uri("/configuraciones/barrios-calles/calles")
                    .retrieve()
                    .body(String.class);

            String txt = convertirATexto(raw, "LISTADO DE CALLES", new String[]{"calNombre", "calCodigo"}, new String[]{"Nombre", "Código"});
            byte[] bytes = txt.getBytes("UTF-8");

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.TEXT_PLAIN);
            headers.setContentDispositionFormData("attachment", "calles.txt");
            headers.setContentLength(bytes.length);

            return ResponseEntity.ok().headers(headers).body(bytes);

        } catch (Exception e) {
            log.error("Error generando TXT calles: {}", e.getMessage());
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * Descarga barrios de una parroquia como TXT
     * GET /ai/download/barrios/{codigoParroquia}
     */
    @GetMapping("/barrios/{codigoParroquia}")
    public ResponseEntity<byte[]> descargarBarrios(@PathVariable String codigoParroquia) {
        log.info("GET /ai/download/barrios/{}", codigoParroquia);
        try {
            String raw = catastroRestClient.get()
                    .uri("/configuraciones/barrios-calles/barrios/" + codigoParroquia)
                    .retrieve()
                    .body(String.class);

            String txt = convertirATexto(raw, "LISTADO DE BARRIOS - Parroquia: " + codigoParroquia,
                    new String[]{"barNombre", "barCodigo"}, new String[]{"Nombre", "Código"});
            byte[] bytes = txt.getBytes("UTF-8");

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.TEXT_PLAIN);
            headers.setContentDispositionFormData("attachment", "barrios_" + codigoParroquia + ".txt");
            headers.setContentLength(bytes.length);

            return ResponseEntity.ok().headers(headers).body(bytes);

        } catch (Exception e) {
            log.error("Error generando TXT barrios: {}", e.getMessage());
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * Descarga predios de un propietario como TXT
     * GET /ai/download/predios/propietario/{propietarioId}
     */
    @GetMapping("/predios/propietario/{propietarioId}")
    public ResponseEntity<byte[]> descargarPrediosPorPropietario(@PathVariable Integer propietarioId) {
        log.info("GET /ai/download/predios/propietario/{}", propietarioId);
        try {
            String raw = catastroRestClient.get()
                    .uri("/certificados/busqueda/propietarios/" + propietarioId + "/predios")
                    .retrieve()
                    .body(String.class);

            String txt = convertirATexto(raw, "PREDIOS DEL PROPIETARIO ID: " + propietarioId,
                    new String[]{"preClaveCatastral", "preDireccion", "preAreaTerreno", "preAreaConstruccion"},
                    new String[]{"Clave Catastral", "Dirección", "Área Terreno", "Área Construcción"});
            byte[] bytes = txt.getBytes("UTF-8");

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.TEXT_PLAIN);
            headers.setContentDispositionFormData("attachment", "predios_propietario_" + propietarioId + ".txt");
            headers.setContentLength(bytes.length);

            return ResponseEntity.ok().headers(headers).body(bytes);

        } catch (Exception e) {
            log.error("Error generando TXT predios: {}", e.getMessage());
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * Convierte el JSON de respuesta del catastro a formato TXT legible
     */
    private String convertirATexto(String json, String titulo, String[] campos, String[] etiquetas) {
        StringBuilder sb = new StringBuilder();
        sb.append("=".repeat(60)).append("\n");
        sb.append("  GLOBALGAD - Sistema Integral Municipal\n");
        sb.append("  ").append(titulo).append("\n");
        sb.append("=".repeat(60)).append("\n\n");

        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode data = root.has("data") ? root.get("data") : root;

            if (!data.isArray() || data.isEmpty()) {
                sb.append("No se encontraron registros.\n");
                return sb.toString();
            }

            sb.append("Total de registros: ").append(data.size()).append("\n");
            sb.append("-".repeat(60)).append("\n\n");

            int num = 1;
            for (JsonNode item : data) {
                sb.append(num++).append(". ");
                for (int i = 0; i < campos.length; i++) {
                    if (item.has(campos[i]) && !item.get(campos[i]).isNull()) {
                        sb.append(etiquetas[i]).append(": ")
                                .append(item.get(campos[i]).asText()).append("  ");
                    }
                }
                // Si no encontró campos específicos, muestra todos los campos del item
                if (sb.toString().endsWith(". ")) {
                    item.fields().forEachRemaining(entry ->
                            sb.append(entry.getKey()).append(": ").append(entry.getValue().asText()).append("  ")
                    );
                }
                sb.append("\n");
            }

        } catch (Exception e) {
            sb.append("Error procesando datos: ").append(e.getMessage()).append("\n");
        }

        sb.append("\n").append("=".repeat(60)).append("\n");
        sb.append("Generado por GlobalGAD AI Assistant\n");
        return sb.toString();
    }
}