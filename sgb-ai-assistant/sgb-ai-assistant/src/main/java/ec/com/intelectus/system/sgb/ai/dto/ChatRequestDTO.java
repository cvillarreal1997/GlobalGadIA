package ec.com.intelectus.system.sgb.ai.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import java.util.List;

@Data
public class ChatRequestDTO {
    @NotBlank(message = "El mensaje no puede estar vacío")
    private String mensaje;
    private String sessionId;
    private List<MessageDTO> historial;

    @Data
    public static class MessageDTO {
        private String role; // "user" o "assistant"
        private String content;
    }
}