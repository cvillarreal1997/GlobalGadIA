package ec.com.intelectus.system.sgb.ai.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestClient;

import java.io.IOException;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class RestClientConfig {

    @Value("${globalgad.gateway.url}")
    private String gatewayUrl;

    private final GatewayAuthService gatewayAuthService;

    @Bean("catastroRestClient")
    public RestClient catastroRestClient() {
        return RestClient.builder()
                .baseUrl(gatewayUrl + "/api/sgt/cat/v1")
                .requestInterceptor(jwtInterceptor())
                .build();
    }

    @Bean("valoracionRestClient")
    public RestClient valoracionRestClient() {
        return RestClient.builder()
                .baseUrl(gatewayUrl + "/api/sgt/val/v1")
                .requestInterceptor(jwtInterceptor())
                .build();
    }

    @Bean("configuracionRestClient")
    public RestClient configuracionRestClient() {
        return RestClient.builder()
                .baseUrl(gatewayUrl + "/api/sgt/con/v1")
                .requestInterceptor(jwtInterceptor())
                .build();
    }

    /**
     * Interceptor que agrega el JWT en cada request al gateway.
     * Si recibe 401, renueva el token y reintenta automáticamente.
     */
    private ClientHttpRequestInterceptor jwtInterceptor() {
        return new ClientHttpRequestInterceptor() {
            @Override
            public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                                ClientHttpRequestExecution execution) throws IOException {

                String token = gatewayAuthService.getToken();
                if (token != null) {
                    request.getHeaders().set("Authorization", "Bearer " + token);
                }

                ClientHttpResponse response = execution.execute(request, body);

                // Si 401, renovar token y reintentar una vez
                if (response.getStatusCode().value() == 401) {
                    log.warn("[RestClient] Token expirado, renovando...");
                    response.close();
                    String newToken = gatewayAuthService.refreshToken();
                    if (newToken != null) {
                        request.getHeaders().set("Authorization", "Bearer " + newToken);
                    }
                    response = execution.execute(request, body);
                }

                return response;
            }
        };
    }
}