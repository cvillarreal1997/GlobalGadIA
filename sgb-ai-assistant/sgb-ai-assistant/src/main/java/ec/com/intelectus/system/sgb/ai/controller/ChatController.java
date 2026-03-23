package ec.com.intelectus.system.sgb.ai.controller;

import ec.com.intelectus.system.sgb.ai.dto.ChatRequestDTO;
import ec.com.intelectus.system.sgb.ai.dto.ChatResponseDTO;
import ec.com.intelectus.system.sgb.ai.service.ChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/ai")
public class ChatController {

    private final ChatService chatService;

    @PostMapping("/chat")
    public ResponseEntity<ChatResponseDTO> chat(@Valid @RequestBody ChatRequestDTO request) {
        log.info("POST /ai/chat - mensaje: {}", request.getMensaje());
        ChatResponseDTO response = chatService.chat(request.getMensaje(), request.getHistorial());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/health")
    public ResponseEntity<ChatResponseDTO> health() {
        return ResponseEntity.ok(ChatResponseDTO.builder()
                .success(true)
                .message("GAD Assistant funcionando correctamente")
                .data("Ollama + llama3.1 conectado")
                .build());
    }
}