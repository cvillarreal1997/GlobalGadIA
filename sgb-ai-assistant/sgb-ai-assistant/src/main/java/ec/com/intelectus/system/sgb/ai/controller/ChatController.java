package ec.com.intelectus.system.sgb.ai.controller;

import ec.com.intelectus.system.sgb.ai.dto.ChatRequestDTO;
import ec.com.intelectus.system.sgb.ai.dto.ChatResponseDTO;
import ec.com.intelectus.system.sgb.ai.service.ChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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

    @GetMapping("/exportar/municipio")
    public ResponseEntity<byte[]> exportarMunicipio(@RequestParam String ruc) {
        log.info("GET /ai/exportar/municipio - ruc: {}", ruc);
        byte[] csv = chatService.exportarPrediosMunicipioCsv(ruc);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"predios_municipio.csv\"")
                .body(csv);
    }
}