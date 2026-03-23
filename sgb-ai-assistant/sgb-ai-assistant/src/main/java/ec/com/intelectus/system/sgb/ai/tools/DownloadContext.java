package ec.com.intelectus.system.sgb.ai.tools;

import lombok.Data;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;

/**
 * Contexto por request para detectar si un tool generó una descarga.
 * Scope de request para que sea thread-safe.
 */
@Data
@Component
@RequestScope
public class DownloadContext {
    private boolean tieneDescarga = false;
    private String downloadUrl;
    private int total;
    private String tipo;
}