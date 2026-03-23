package ec.com.intelectus.system.sgb.ai.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ChatResponseDTO {
    private boolean success;
    private String message;
    private String data;
    private String moduloUsado;

    // Descarga
    private Boolean tieneDescarga;
    private String downloadUrl;
    private Integer totalRegistros;
    private String tipoDescarga;
}