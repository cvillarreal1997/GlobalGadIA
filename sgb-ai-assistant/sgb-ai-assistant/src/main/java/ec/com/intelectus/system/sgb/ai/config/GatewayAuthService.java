package ec.com.intelectus.system.sgb.ai.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;

@Slf4j
@Component
public class GatewayAuthService {

    @Value("${globalgad.gateway.auth-url}")
    private String authUrl;

    @Value("${globalgad.gateway.username}")
    private String username;

    @Value("${globalgad.gateway.password}")
    private String password;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestClient authClient = RestClient.create();

    private String cachedToken = null;
    private Instant tokenExpiry = Instant.MIN;

    /**
     * Retorna un token JWT válido.
     * Si el token actual sigue vigente lo reutiliza, sino hace login de nuevo.
     */
    public String getToken() {
        if (cachedToken != null && Instant.now().isBefore(tokenExpiry)) {
            log.debug("[GatewayAuth] Reutilizando token vigente");
            return cachedToken;
        }
        return login();
    }

    private String login() {
        log.info("[GatewayAuth] Obteniendo nuevo token del gateway...");
        try {
            String body = String.format("{\"username\":\"%s\",\"password\":\"%s\"}", username, password);

            String response = authClient.post()
                    .uri(authUrl)
                    .header("Content-Type", "application/json")
                    .body(body)
                    .retrieve()
                    .body(String.class);

            JsonNode json = objectMapper.readTree(response);

            // Intentar diferentes estructuras de respuesta
            String token = null;
            if (json.has("data") && json.get("data").has("token")) {
                token = json.get("data").get("token").asText();
            } else if (json.has("token")) {
                token = json.get("token").asText();
            } else if (json.has("data") && json.get("data").has("accessToken")) {
                token = json.get("data").get("accessToken").asText();
            } else if (json.has("accessToken")) {
                token = json.get("accessToken").asText();
            }

            if (token == null || token.isBlank()) {
                log.error("[GatewayAuth] No se encontró token en la respuesta: {}", response);
                return null;
            }

            cachedToken = token;
            // Renovar 5 minutos antes de que expire (asumimos 1 hora de validez)
            tokenExpiry = Instant.now().plusSeconds(3300);
            log.info("[GatewayAuth] Token obtenido exitosamente");
            return cachedToken;

        } catch (Exception e) {
            log.error("[GatewayAuth] Error al obtener token: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Fuerza renovación del token (útil cuando el gateway retorna 401)
     */
    public String refreshToken() {
        cachedToken = null;
        tokenExpiry = Instant.MIN;
        return login();
    }
}