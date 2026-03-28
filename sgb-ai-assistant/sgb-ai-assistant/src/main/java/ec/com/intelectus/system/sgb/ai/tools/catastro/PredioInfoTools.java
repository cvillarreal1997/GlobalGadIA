package ec.com.intelectus.system.sgb.ai.tools.catastro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
public class PredioInfoTools {

    private final RestClient catastroRestClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PredioInfoTools(@Qualifier("catastroRestClient") RestClient catastroRestClient) {
        this.catastroRestClient = catastroRestClient;
    }

    /**
     * Obtiene y formatea la información principal de un predio por clave catastral.
     * Usa el endpoint /consultar-geometria/predio/cargar-informacion (NO certificados).
     */
    public String obtenerInfoPredioPorClave(String clave) {
        log.info("[PredioInfoTools] obtenerInfoPredioPorClave: '{}'", clave);
        try {
            String raw = catastroRestClient.get()
                    .uri(ub -> ub.path("/consultar-geometria/predio/cargar-informacion")
                            .queryParam("claveCatastral", clave).build())
                    .retrieve()
                    .body(String.class);

            if (raw == null || raw.isBlank()) {
                return "No se encontró información para la clave " + clave;
            }
            log.info("[PredioInfoTools] raw ({} chars): {}", raw.length(),
                    raw.substring(0, Math.min(300, raw.length())));

            JsonNode root = objectMapper.readTree(raw);
            JsonNode data = root.has("data") ? root.get("data") : root;

            if (data == null || data.isNull() || data.isMissingNode()) {
                return "No se encontró el predio con clave " + clave;
            }

            return formatearPredioPrincipal(data, clave);

        } catch (RestClientException e) {
            log.error("[PredioInfoTools] Error consultando predio {}: {}", clave, e.getMessage());
            return "Error al consultar el predio " + clave + ". Verifica que el servicio catastral esté activo.";
        } catch (Exception e) {
            log.error("[PredioInfoTools] Error inesperado: {}", e.getMessage());
            return "Error procesando la información del predio.";
        }
    }

    /**
     * Busca todos los predios (urbanos y rurales) de un propietario por número de identificación.
     */
    public String buscarPrediosPorIdentificacion(String identificacion) {
        log.info("[PredioInfoTools] buscarPrediosPorIdentificacion: '{}'", identificacion);
        try {
            List<String> resultado = new ArrayList<>();

            // Predios urbanos
            try {
                String rawUrb = catastroRestClient.get()
                        .uri("/propietarios-predio/predios/propietario/urbano/" + identificacion)
                        .retrieve().body(String.class);
                resultado.addAll(extraerClavesDeListaPredios(rawUrb, "urbano"));
            } catch (Exception e) {
                log.warn("[PredioInfoTools] Predios urbanos: {}", e.getMessage());
            }

            // Predios rurales
            try {
                String rawRur = catastroRestClient.get()
                        .uri("/propietarios-predio/predios/propietario/rural/" + identificacion)
                        .retrieve().body(String.class);
                resultado.addAll(extraerClavesDeListaPredios(rawRur, "rural"));
            } catch (Exception e) {
                log.warn("[PredioInfoTools] Predios rurales: {}", e.getMessage());
            }

            if (resultado.isEmpty()) {
                return "No se encontraron predios para la identificación: " + identificacion;
            }

            StringBuilder sb = new StringBuilder();
            sb.append("**Predios del propietario** (identificación: **").append(identificacion).append("**):\n\n");
            for (String clave : resultado) {
                sb.append("• ").append(clave).append("\n");
            }
            sb.append("\nEscribe la clave catastral para ver los detalles y ubicarla en el mapa.");
            return sb.toString();

        } catch (Exception e) {
            log.error("[PredioInfoTools] Error buscando predios por identificacion: {}", e.getMessage());
            return "Error al buscar predios del propietario.";
        }
    }

    /**
     * Busca propietarios por nombre, apellido o número de identificación.
     */
    public String buscarPropietarios(String criterio) {
        log.info("[PredioInfoTools] buscarPropietarios: '{}'", criterio);
        try {
            String raw = catastroRestClient.get()
                    .uri(ub -> ub.path("/certificados/busqueda/propietarios/autocomplete")
                            .queryParam("q", criterio).build())
                    .retrieve().body(String.class);

            if (raw == null || raw.isBlank()) {
                return "No se encontraron propietarios para: " + criterio;
            }

            JsonNode root = objectMapper.readTree(raw);
            JsonNode lista = root.isArray() ? root : (root.has("data") ? root.get("data") : root);

            if (!lista.isArray() || lista.size() == 0) {
                return "No se encontraron propietarios para: " + criterio;
            }

            StringBuilder sb = new StringBuilder();
            sb.append("**Propietarios encontrados (").append(lista.size()).append("):**\n\n");
            for (JsonNode p : lista) {
                String nombre = getStr(p, "nombreCompletoPropietario", "").trim();
                if (nombre.isEmpty()) {
                    nombre = (getStr(p, "proNombre", "") + " " + getStr(p, "proApellido", "")).trim();
                }
                String id = getStr(p, "proNumIdentificacion", "");
                sb.append("• **").append(nombre).append("**");
                if (!id.isEmpty()) sb.append(" — ").append(id);
                sb.append("\n");
            }
            sb.append("\nPara ver los predios de un propietario escribe: \"predios de [cédula]\"");
            return sb.toString();

        } catch (RestClientException e) {
            log.error("[PredioInfoTools] Error buscando propietarios '{}': {}", criterio, e.getMessage());
            return "Error al buscar propietarios: " + e.getMessage();
        } catch (Exception e) {
            log.error("[PredioInfoTools] Error inesperado: {}", e.getMessage());
            return "Error procesando la búsqueda de propietarios.";
        }
    }

    /** DTO interno con la información del municipio y sus claves catastrales crudas. */
    public record MunicipioResult(String nombrePropietario, String ruc, List<String> claves) {}

    /**
     * Busca al Municipio de Tena como propietario y retorna sus claves catastrales.
     * Prueba varios términos de búsqueda y filtra el resultado que corresponda al GAD de Tena.
     */
    public MunicipioResult buscarClavesPrediosMunicipio() {
        log.info("[PredioInfoTools] buscarClavesPrediosMunicipio");
        // Términos de búsqueda en orden de prioridad
        String[] terminos = { "municipio tena", "gad tena", "tena", "municipio" };

        for (String termino : terminos) {
            try {
                String rawProp = catastroRestClient.get()
                        .uri(ub -> ub.path("/certificados/busqueda/propietarios/autocomplete")
                                .queryParam("q", termino).build())
                        .retrieve().body(String.class);

                if (rawProp == null || rawProp.isBlank()) continue;

                JsonNode root = objectMapper.readTree(rawProp);
                JsonNode lista = root.isArray() ? root : (root.has("data") ? root.get("data") : root);
                if (!lista.isArray() || lista.size() == 0) continue;

                // Buscar el que sea el GAD/Municipio de Tena (no el consorcio ni otras entidades)
                String ruc = null;
                String nombre = null;
                for (JsonNode p : lista) {
                    String nom = getStr(p, "nombreCompletoPropietario",
                            (getStr(p, "proNombre", "") + " " + getStr(p, "proApellido", "")).trim())
                            .toUpperCase();
                    String id = getStr(p, "proNumIdentificacion", "");
                    // Preferir entidad con "TENA" y "MUNICIPIO" o "GAD" pero sin "CONSORCIO"
                    boolean esTena = nom.contains("TENA");
                    boolean esMunicipio = nom.contains("MUNICIPIO") || nom.contains("GAD") || nom.contains("GOBIERNO");
                    boolean esConsorcio = nom.contains("CONSORCIO") || nom.contains("MANCOMUNIDAD");
                    if (esTena && esMunicipio && !esConsorcio && !id.isBlank()) {
                        ruc = id;
                        nombre = nom;
                        break;
                    }
                }

                if (ruc == null || ruc.isBlank()) continue;

                // Cargar claves de predios urbanos y rurales
                List<String> claves = new ArrayList<>();
                try {
                    String rawUrb = catastroRestClient.get()
                            .uri("/propietarios-predio/predios/propietario/urbano/" + ruc)
                            .retrieve().body(String.class);
                    claves.addAll(extraerClavesCrudas(rawUrb));
                } catch (Exception e) {
                    log.warn("[PredioInfoTools] Predios urbanos municipio: {}", e.getMessage());
                }
                try {
                    String rawRur = catastroRestClient.get()
                            .uri("/propietarios-predio/predios/propietario/rural/" + ruc)
                            .retrieve().body(String.class);
                    claves.addAll(extraerClavesCrudas(rawRur));
                } catch (Exception e) {
                    log.warn("[PredioInfoTools] Predios rurales municipio: {}", e.getMessage());
                }

                log.info("[PredioInfoTools] Municipio encontrado: {} ({}) — {} predios", nombre, ruc, claves.size());
                return new MunicipioResult(nombre, ruc, claves);

            } catch (Exception e) {
                log.warn("[PredioInfoTools] Término '{}' falló: {}", termino, e.getMessage());
            }
        }

        return new MunicipioResult(null, null, List.of());
    }

    /**
     * Retorna todas las claves catastrales (urbanas + rurales) de un propietario por RUC.
     * Usado para la generación del CSV de exportación.
     */
    public List<String> getClavesParaExport(String ruc) {
        List<String> claves = new ArrayList<>();
        try {
            String rawUrb = catastroRestClient.get()
                    .uri("/propietarios-predio/predios/propietario/urbano/" + ruc)
                    .retrieve().body(String.class);
            claves.addAll(extraerClavesCrudas(rawUrb));
        } catch (Exception e) {
            log.warn("[PredioInfoTools] Export predios urbanos {}: {}", ruc, e.getMessage());
        }
        try {
            String rawRur = catastroRestClient.get()
                    .uri("/propietarios-predio/predios/propietario/rural/" + ruc)
                    .retrieve().body(String.class);
            claves.addAll(extraerClavesCrudas(rawRur));
        } catch (Exception e) {
            log.warn("[PredioInfoTools] Export predios rurales {}: {}", ruc, e.getMessage());
        }
        return claves;
    }

    /**
     * Obtiene los campos de un predio como arreglo de strings para la fila CSV:
     * [clave, nombre, dirección, propietario, cédula/ruc, áreaTerreno, áreaConstrucción, dominio]
     */
    public String[] obtenerCamposParaExport(String clave) {
        try {
            String raw = catastroRestClient.get()
                    .uri(ub -> ub.path("/consultar-geometria/predio/cargar-informacion")
                            .queryParam("claveCatastral", clave).build())
                    .retrieve().body(String.class);
            if (raw == null || raw.isBlank()) return new String[]{clave, "", "", "", "", "", "", ""};
            JsonNode root = objectMapper.readTree(raw);
            JsonNode data = root.has("data") ? root.get("data") : root;
            if (data == null || data.isNull()) return new String[]{clave, "", "", "", "", "", "", ""};
            return new String[]{
                    getStr(data, "codigoCatastral", clave),
                    getStr(data, "nombrePredio", ""),
                    getStr(data, "direccionPrincipal", ""),
                    getStr(data, "nombrePropietario", ""),
                    getStr(data, "cedulaPropietario", ""),
                    getStr(data, "areaTotalTerreno", ""),
                    getStr(data, "areaTotalConstruccion", ""),
                    getStr(data, "dominio", ""),
            };
        } catch (Exception e) {
            log.warn("[PredioInfoTools] Export campos {}: {}", clave, e.getMessage());
            return new String[]{clave, "", "", "", "", "", "", ""};
        }
    }

    /** Extrae claves catastrales crudas (sin sufijo tipo) de la respuesta del endpoint de predios. */
    private List<String> extraerClavesCrudas(String raw) throws Exception {
        List<String> claves = new ArrayList<>();
        if (raw == null || raw.isBlank()) return claves;
        JsonNode root = objectMapper.readTree(raw);
        JsonNode lista = root.isArray() ? root : (root.has("data") ? root.get("data") : root);
        if (!lista.isArray()) return claves;
        for (JsonNode item : lista) {
            String clave = getStr(item, "preCodigoCatastral",
                    getStr(item, "codigoCatastral", ""));
            if (!clave.isEmpty()) claves.add(clave);
        }
        return claves;
    }

    // ─── helpers ──────────────────────────────────────────────────────────────

    private String formatearPredioPrincipal(JsonNode data, String clave) {
        String codigo      = getStr(data, "codigoCatastral", clave);
        String nombre      = getStr(data, "nombrePredio", "");
        String direccion   = getStr(data, "direccionPrincipal", "");
        String areaTer     = getStr(data, "areaTotalTerreno", "");
        String areaConst   = getStr(data, "areaTotalConstruccion", "");
        String dominio     = getStr(data, "dominio", "");
        String propietario = getStr(data, "nombrePropietario", "");
        String cedula      = getStr(data, "cedulaPropietario", "");
        String geoJson     = getStr(data, "geometriaGeoJson", "");

        StringBuilder sb = new StringBuilder();
        sb.append("**Clave Catastral:** ").append(codigo).append("\n");
        if (!nombre.isEmpty() && !nombre.equals("null"))
            sb.append("**Nombre:** ").append(nombre).append("\n");
        if (!direccion.isEmpty() && !direccion.equals("null"))
            sb.append("**Dirección:** ").append(direccion).append("\n");
        if (!propietario.isEmpty() && !propietario.equals("null"))
            sb.append("**Propietario:** ").append(propietario).append("\n");
        if (!cedula.isEmpty() && !cedula.equals("null"))
            sb.append("**Cédula/RUC:** ").append(cedula).append("\n");
        if (!areaTer.isEmpty() && !areaTer.equals("0") && !areaTer.equals("null"))
            sb.append("**Área Terreno:** ").append(areaTer).append(" m²\n");
        if (!areaConst.isEmpty() && !areaConst.equals("0") && !areaConst.equals("null"))
            sb.append("**Área Construcción:** ").append(areaConst).append(" m²\n");
        if (!dominio.isEmpty() && !dominio.equals("null"))
            sb.append("**Dominio:** ").append(dominio).append("\n");

        if (geoJson.isEmpty() || geoJson.equals("null")) {
            sb.append("\n_Este predio no tiene geometría registrada en el sistema._");
        }

        return sb.toString();
    }

    private List<String> extraerClavesDeListaPredios(String raw, String tipo) throws Exception {
        List<String> claves = new ArrayList<>();
        if (raw == null || raw.isBlank()) return claves;
        JsonNode root = objectMapper.readTree(raw);
        JsonNode lista = root.isArray() ? root : (root.has("data") ? root.get("data") : root);
        if (!lista.isArray()) return claves;
        for (JsonNode item : lista) {
            String clave = getStr(item, "preCodigoCatastral",
                    getStr(item, "codigoCatastral", ""));
            if (!clave.isEmpty()) claves.add(clave + " (" + tipo + ")");
        }
        return claves;
    }

    private String getStr(JsonNode node, String field, String defaultVal) {
        if (node != null && node.has(field) && !node.get(field).isNull()) {
            return node.get(field).asText(defaultVal);
        }
        return defaultVal;
    }
}
