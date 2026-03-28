package ec.com.intelectus.system.sgb.ai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * Consultas directas a la BD catastral (tena_actual).
 * Permite búsquedas por calle, avalúo, área, barrio, etc.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatastroQueryService {

    private final JdbcTemplate jdbc;

    public record PredioResumen(
            String clave,
            String direccion,
            String propietario,
            BigDecimal avaluoTotal,
            BigDecimal areaTer,
            BigDecimal areaConst
    ) {}

    private static final String SELECT_BASE = """
            SELECT DISTINCT ON (p.pre_codigo_catastral)
                   p.pre_codigo_catastral                                           AS clave,
                   COALESCE(p.pre_direccion_principal, '')                          AS direccion,
                   TRIM(CONCAT(COALESCE(gp.pro_nombre,''), ' ', COALESCE(gp.pro_apellido,''))) AS propietario,
                   COALESCE(v.vap_val_total_terreno, 0)
                       + COALESCE(v.vap_val_total_construccion, 0)
                       + COALESCE(v.vap_val_total_mejora, 0)                       AS avaluo_total,
                   COALESCE(p.pre_area_total_ter, 0)                               AS area_ter,
                   COALESCE(p.pre_area_total_const, 0)                             AS area_const
            FROM catastro.cat_predio p
            LEFT JOIN catastro.cat_valor_predio      v  ON p.pre_id = v.pre_id
            LEFT JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id
                                                        AND pp.prp_representante = 1
            LEFT JOIN gestion.ges_propietario        gp ON pp.pro_id = gp.pro_id
            """;

    private static final org.springframework.jdbc.core.RowMapper<PredioResumen> ROW_MAPPER =
            (rs, n) -> new PredioResumen(
                    rs.getString("clave"),
                    rs.getString("direccion"),
                    rs.getString("propietario"),
                    rs.getBigDecimal("avaluo_total"),
                    rs.getBigDecimal("area_ter"),
                    rs.getBigDecimal("area_const")
            );

    /** Predios que tienen frente a una calle cuyo nombre coincide (insensible a mayúsculas/acentos). */
    public List<PredioResumen> buscarPorCalle(String nombreCalle) {
        log.info("[CatastroQuery] Calle: '{}'", nombreCalle);
        String sql = SELECT_BASE + """
                JOIN catastro.cat_calle_predio  cp ON p.pre_id   = cp.pre_id
                JOIN catastro.cat_calle_barrio  cb ON cp.cab_id  = cb.cab_id
                JOIN catastro.cat_calle         c  ON cb.cal_id  = c.cal_id
                WHERE p.pre_estado = 1
                  AND UPPER(c.cal_nombre) LIKE UPPER(?)
                ORDER BY p.pre_codigo_catastral
                LIMIT 100
                """;
        return jdbc.query(sql, ROW_MAPPER, "%" + nombreCalle + "%");
    }

    /** Predios cuyo avalúo total (terreno + construcción + mejoras) cae en el rango [min, max]. */
    public List<PredioResumen> buscarPorRangoAvaluo(BigDecimal min, BigDecimal max) {
        log.info("[CatastroQuery] Avalúo entre {} y {}", min, max);
        String sql = SELECT_BASE + """
                WHERE p.pre_estado = 1
                  AND (COALESCE(v.vap_val_total_terreno, 0)
                       + COALESCE(v.vap_val_total_construccion, 0)
                       + COALESCE(v.vap_val_total_mejora, 0)) BETWEEN ? AND ?
                ORDER BY avaluo_total
                LIMIT 100
                """;
        return jdbc.query(sql, ROW_MAPPER, min, max);
    }

    /** Predios cuya área de terreno cae en el rango [min, max] m². */
    public List<PredioResumen> buscarPorAreaTerreno(BigDecimal min, BigDecimal max) {
        log.info("[CatastroQuery] Área terreno entre {} y {} m²", min, max);
        String sql = SELECT_BASE + """
                WHERE p.pre_estado = 1
                  AND COALESCE(p.pre_area_total_ter, 0) BETWEEN ? AND ?
                ORDER BY p.pre_area_total_ter
                LIMIT 100
                """;
        return jdbc.query(sql, ROW_MAPPER, min, max);
    }

    /** Predios sin construcción registrada (área de construcción = 0). */
    public List<PredioResumen> buscarSinConstruccion() {
        log.info("[CatastroQuery] Predios sin construcción");
        String sql = SELECT_BASE + """
                WHERE p.pre_estado = 1
                  AND COALESCE(p.pre_area_total_const, 0) = 0
                ORDER BY p.pre_codigo_catastral
                LIMIT 100
                """;
        return jdbc.query(sql, ROW_MAPPER);
    }

    /** Predios ubicados en un barrio cuyo nombre coincide. */
    public List<PredioResumen> buscarPorBarrio(String nombreBarrio) {
        log.info("[CatastroQuery] Barrio: '{}'", nombreBarrio);
        String sql = SELECT_BASE + """
                JOIN catastro.cat_calle_predio  cp ON p.pre_id  = cp.pre_id
                JOIN catastro.cat_calle_barrio  cb ON cp.cab_id = cb.cab_id
                JOIN catastro.cat_barrio        b  ON cb.bar_id = b.bar_id
                WHERE p.pre_estado = 1
                  AND UPPER(b.bar_nombre) LIKE UPPER(?)
                ORDER BY p.pre_codigo_catastral
                LIMIT 100
                """;
        return jdbc.query(sql, ROW_MAPPER, "%" + nombreBarrio + "%");
    }
}
