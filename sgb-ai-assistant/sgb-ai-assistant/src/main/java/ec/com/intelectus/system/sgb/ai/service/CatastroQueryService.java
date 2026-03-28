package ec.com.intelectus.system.sgb.ai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * Consultas directas a la BD catastral (tena_actual).
 * Cubre: predios por calle/barrio/avalúo/área, deudas (predial/agua/general),
 * agua potable, actividades económicas, mejoras, regulación y transferencias.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatastroQueryService {

    private final JdbcTemplate jdbc;

    // ── Records ─────────────────────────────────────────────────────────────

    public record PredioResumen(
            String clave,
            String direccion,
            String propietario,
            BigDecimal avaluoTotal,
            BigDecimal areaTer,
            BigDecimal areaConst
    ) {}

    /** Predio con información extra contextual (deuda, nombre negocio, etc.). */
    public record PredioConInfo(
            String clave,
            String direccion,
            String propietario,
            String extra       // ej: "Deuda: $230.00" / "Negocio: FERRETERÍA LA PAZ"
    ) {}

    // ── Row mappers ─────────────────────────────────────────────────────────

    private static final RowMapper<PredioResumen> RESUMEN_MAPPER =
            (rs, n) -> new PredioResumen(
                    rs.getString("clave"),
                    rs.getString("direccion"),
                    rs.getString("propietario"),
                    rs.getBigDecimal("avaluo_total"),
                    rs.getBigDecimal("area_ter"),
                    rs.getBigDecimal("area_const")
            );

    private static final RowMapper<PredioConInfo> INFO_MAPPER =
            (rs, n) -> new PredioConInfo(
                    rs.getString("clave"),
                    rs.getString("direccion"),
                    rs.getString("propietario"),
                    rs.getString("extra")
            );

    // ── SELECT base (predio + propietario + avalúo) ──────────────────────────

    private static final String BASE = """
            SELECT DISTINCT ON (p.pre_codigo_catastral)
                   p.pre_codigo_catastral AS clave,
                   COALESCE(p.pre_direccion_principal,'') AS direccion,
                   TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                   COALESCE(v.vap_val_total_terreno,0)+COALESCE(v.vap_val_total_construccion,0)+COALESCE(v.vap_val_total_mejora,0) AS avaluo_total,
                   COALESCE(p.pre_area_total_ter,0) AS area_ter,
                   COALESCE(p.pre_area_total_const,0) AS area_const
            FROM catastro.cat_predio p
            LEFT JOIN catastro.cat_valor_predio       v  ON p.pre_id = v.pre_id
            LEFT JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id AND pp.prp_representante = 1
            LEFT JOIN gestion.ges_propietario         gp ON pp.pro_id = gp.pro_id
            """;

    // ════════════════════════════════════════════════════════════════════════
    //  1. BÚSQUEDAS GEOGRÁFICAS
    // ════════════════════════════════════════════════════════════════════════

    public List<PredioResumen> buscarPorCalle(String nombre) {
        log.info("[CatastroQuery] Calle: '{}'", nombre);
        return jdbc.query(BASE + """
                JOIN catastro.cat_calle_predio cp ON p.pre_id  = cp.pre_id
                JOIN catastro.cat_calle_barrio cb ON cp.cab_id = cb.cab_id
                JOIN catastro.cat_calle        c  ON cb.cal_id = c.cal_id
                WHERE p.pre_estado = 1 AND UPPER(c.cal_nombre) LIKE UPPER(?)
                ORDER BY p.pre_codigo_catastral LIMIT 100
                """, RESUMEN_MAPPER, "%" + nombre + "%");
    }

    public List<PredioResumen> buscarPorBarrio(String nombre) {
        log.info("[CatastroQuery] Barrio: '{}'", nombre);
        return jdbc.query(BASE + """
                JOIN catastro.cat_calle_predio cp ON p.pre_id  = cp.pre_id
                JOIN catastro.cat_calle_barrio cb ON cp.cab_id = cb.cab_id
                JOIN catastro.cat_barrio       b  ON cb.bar_id = b.bar_id
                WHERE p.pre_estado = 1 AND UPPER(b.bar_nombre) LIKE UPPER(?)
                ORDER BY p.pre_codigo_catastral LIMIT 100
                """, RESUMEN_MAPPER, "%" + nombre + "%");
    }

    // ════════════════════════════════════════════════════════════════════════
    //  2. FILTROS DE AVALÚO Y ÁREA
    // ════════════════════════════════════════════════════════════════════════

    public List<PredioResumen> buscarPorRangoAvaluo(BigDecimal min, BigDecimal max) {
        log.info("[CatastroQuery] Avalúo entre {} y {}", min, max);
        return jdbc.query(BASE + """
                WHERE p.pre_estado = 1
                  AND (COALESCE(v.vap_val_total_terreno,0)+COALESCE(v.vap_val_total_construccion,0)+COALESCE(v.vap_val_total_mejora,0)) BETWEEN ? AND ?
                ORDER BY avaluo_total LIMIT 100
                """, RESUMEN_MAPPER, min, max);
    }

    public List<PredioResumen> buscarPorAreaTerreno(BigDecimal min, BigDecimal max) {
        log.info("[CatastroQuery] Área terreno entre {} y {} m²", min, max);
        return jdbc.query(BASE + """
                WHERE p.pre_estado = 1 AND COALESCE(p.pre_area_total_ter,0) BETWEEN ? AND ?
                ORDER BY p.pre_area_total_ter LIMIT 100
                """, RESUMEN_MAPPER, min, max);
    }

    public List<PredioResumen> buscarSinConstruccion() {
        log.info("[CatastroQuery] Sin construcción");
        return jdbc.query(BASE + """
                WHERE p.pre_estado = 1 AND COALESCE(p.pre_area_total_const,0) = 0
                ORDER BY p.pre_codigo_catastral LIMIT 100
                """, RESUMEN_MAPPER);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  3. DEUDAS Y TRIBUTOS
    // ════════════════════════════════════════════════════════════════════════

    /**
     * Predios cuyos propietarios tienen cualquier deuda pendiente (estado_cobro=2, monto>0).
     * Une via cédula del propietario → tributo.
     */
    public List<PredioConInfo> buscarPrediosConDeuda() {
        log.info("[CatastroQuery] Predios con deuda pendiente");
        String sql = """
                SELECT p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                       '$' || TO_CHAR(SUM(t.trc_total_cobro),'FM999,999,990.00') AS extra
                FROM catastro.cat_predio p
                JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id
                JOIN gestion.ges_propietario gp ON pp.pro_id = gp.pro_id
                JOIN cajaunica.caj_tributo_calculo t ON t.trc_contribuyente_id = gp.pro_num_identificacion
                WHERE p.pre_estado = 1 AND t.trc_estado_cobro = 2 AND t.trc_total_cobro > 0
                GROUP BY p.pre_codigo_catastral, p.pre_direccion_principal, gp.pro_nombre, gp.pro_apellido
                ORDER BY SUM(t.trc_total_cobro) DESC
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER);
    }

    /**
     * Predios con deuda VENCIDA (fecha de vencimiento ya pasó).
     */
    public List<PredioConInfo> buscarPrediosConDeudaVencida() {
        log.info("[CatastroQuery] Predios con deuda vencida");
        String sql = """
                SELECT p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                       '$' || TO_CHAR(SUM(t.trc_total_cobro),'FM999,999,990.00') || ' (vence: ' || MIN(t.trc_fecha_vencimiento::text) || ')' AS extra
                FROM catastro.cat_predio p
                JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id
                JOIN gestion.ges_propietario gp ON pp.pro_id = gp.pro_id
                JOIN cajaunica.caj_tributo_calculo t ON t.trc_contribuyente_id = gp.pro_num_identificacion
                WHERE p.pre_estado = 1 AND t.trc_estado_cobro = 2
                  AND t.trc_total_cobro > 0 AND t.trc_fecha_vencimiento < CURRENT_DATE
                GROUP BY p.pre_codigo_catastral, p.pre_direccion_principal, gp.pro_nombre, gp.pro_apellido
                ORDER BY SUM(t.trc_total_cobro) DESC
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER);
    }

    /**
     * Predios con deuda de impuesto predial (urbano trb_id=1 o rural trb_id=5).
     */
    public List<PredioConInfo> buscarPrediosConDeudaPredial() {
        log.info("[CatastroQuery] Predios con deuda predial");
        String sql = """
                SELECT p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                       'Predial: $' || TO_CHAR(SUM(t.trc_total_cobro),'FM999,999,990.00') AS extra
                FROM catastro.cat_predio p
                JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id
                JOIN gestion.ges_propietario gp ON pp.pro_id = gp.pro_id
                JOIN cajaunica.caj_tributo_calculo t ON t.trc_contribuyente_id = gp.pro_num_identificacion
                JOIN determinacion.det_valor_hg h ON h.heg_ide_titulo = t.trc_numero_titulo
                WHERE p.pre_estado = 1 AND t.trc_estado_cobro = 2 AND t.trc_total_cobro > 0
                  AND h.trb_id IN (1, 5)
                GROUP BY p.pre_codigo_catastral, p.pre_direccion_principal, gp.pro_nombre, gp.pro_apellido
                ORDER BY SUM(t.trc_total_cobro) DESC
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER);
    }

    /**
     * Predios con deuda de agua potable (trb_id=43, enlace directo por clave catastral).
     */
    public List<PredioConInfo> buscarPrediosConDeudaAgua() {
        log.info("[CatastroQuery] Predios con deuda de agua");
        String sql = """
                SELECT DISTINCT ON (p.pre_codigo_catastral)
                       p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                       'Agua: $' || TO_CHAR(SUM(t.trc_total_cobro) OVER (PARTITION BY h.heg_clave_catastral),'FM999,999,990.00') AS extra
                FROM determinacion.det_valor_hg h
                JOIN cajaunica.caj_tributo_calculo t ON h.heg_ide_titulo = t.trc_numero_titulo
                JOIN catastro.cat_predio p ON p.pre_codigo_catastral = h.heg_clave_catastral
                LEFT JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id AND pp.prp_representante = 1
                LEFT JOIN gestion.ges_propietario gp ON pp.pro_id = gp.pro_id
                WHERE h.trb_id = 43 AND t.trc_estado_cobro = 2 AND t.trc_total_cobro > 0
                  AND h.heg_clave_catastral NOT IN ('','0') AND p.pre_estado = 1
                ORDER BY p.pre_codigo_catastral, t.trc_total_cobro DESC
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER);
    }

    /**
     * Predios con deuda mayor a un monto específico.
     */
    public List<PredioConInfo> buscarPrediosConDeudaMayorA(BigDecimal monto) {
        log.info("[CatastroQuery] Predios con deuda > {}", monto);
        String sql = """
                SELECT p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                       '$' || TO_CHAR(SUM(t.trc_total_cobro),'FM999,999,990.00') AS extra
                FROM catastro.cat_predio p
                JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id
                JOIN gestion.ges_propietario gp ON pp.pro_id = gp.pro_id
                JOIN cajaunica.caj_tributo_calculo t ON t.trc_contribuyente_id = gp.pro_num_identificacion
                WHERE p.pre_estado = 1 AND t.trc_estado_cobro = 2 AND t.trc_total_cobro > 0
                GROUP BY p.pre_codigo_catastral, p.pre_direccion_principal, gp.pro_nombre, gp.pro_apellido
                HAVING SUM(t.trc_total_cobro) > ?
                ORDER BY SUM(t.trc_total_cobro) DESC
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER, monto);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  4. AGUA POTABLE
    // ════════════════════════════════════════════════════════════════════════

    public List<PredioConInfo> buscarPrediosConAgua() {
        log.info("[CatastroQuery] Predios con cuenta de agua activa");
        String sql = """
                SELECT DISTINCT ON (p.pre_codigo_catastral)
                       p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                       'Cta: ' || s.cue_numero_cta AS extra
                FROM catastro.cat_predio p
                JOIN servicios.ser_cuenta s ON p.pre_id = s.pre_id
                LEFT JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id AND pp.prp_representante = 1
                LEFT JOIN gestion.ges_propietario gp ON pp.pro_id = gp.pro_id
                WHERE p.pre_estado = 1 AND s.cue_estado = 'A'
                ORDER BY p.pre_codigo_catastral
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER);
    }

    public List<PredioResumen> buscarPrediosSinAgua() {
        log.info("[CatastroQuery] Predios sin cuenta de agua");
        return jdbc.query(BASE + """
                WHERE p.pre_estado = 1
                  AND NOT EXISTS (SELECT 1 FROM servicios.ser_cuenta s WHERE s.pre_id = p.pre_id AND s.cue_estado = 'A')
                ORDER BY p.pre_codigo_catastral LIMIT 100
                """, RESUMEN_MAPPER);
    }

    public List<PredioConInfo> buscarPrediosConAguaSuspendida() {
        log.info("[CatastroQuery] Predios con agua suspendida");
        String sql = """
                SELECT DISTINCT ON (p.pre_codigo_catastral)
                       p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                       'Cta: ' || s.cue_numero_cta || ' [SUSPENDIDA]' AS extra
                FROM catastro.cat_predio p
                JOIN servicios.ser_cuenta s ON p.pre_id = s.pre_id
                LEFT JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id AND pp.prp_representante = 1
                LEFT JOIN gestion.ges_propietario gp ON pp.pro_id = gp.pro_id
                WHERE p.pre_estado = 1 AND s.cue_estado = 'S'
                ORDER BY p.pre_codigo_catastral
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  5. ACTIVIDADES ECONÓMICAS / PATENTES
    // ════════════════════════════════════════════════════════════════════════

    public List<PredioConInfo> buscarPrediosConNegocio() {
        log.info("[CatastroQuery] Predios con actividad económica");
        String sql = """
                SELECT DISTINCT ON (p.pre_codigo_catastral)
                       p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                       e.est_nombre_comercial AS extra
                FROM catastro.cat_predio p
                JOIN patente.pat_establecimiento e ON p.pre_id = e.pre_id
                LEFT JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id AND pp.prp_representante = 1
                LEFT JOIN gestion.ges_propietario gp ON pp.pro_id = gp.pro_id
                WHERE p.pre_estado = 1 AND e.est_estado = 1
                ORDER BY p.pre_codigo_catastral
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER);
    }

    public List<PredioConInfo> buscarPrediosPorNombreNegocio(String nombre) {
        log.info("[CatastroQuery] Negocio: '{}'", nombre);
        String sql = """
                SELECT DISTINCT ON (p.pre_codigo_catastral)
                       p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                       e.est_nombre_comercial AS extra
                FROM catastro.cat_predio p
                JOIN patente.pat_establecimiento e ON p.pre_id = e.pre_id
                LEFT JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id AND pp.prp_representante = 1
                LEFT JOIN gestion.ges_propietario gp ON pp.pro_id = gp.pro_id
                WHERE p.pre_estado = 1 AND e.est_estado = 1
                  AND UPPER(e.est_nombre_comercial) LIKE UPPER(?)
                ORDER BY p.pre_codigo_catastral
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER, "%" + nombre + "%");
    }

    // ════════════════════════════════════════════════════════════════════════
    //  6. CONTRIBUCIÓN ESPECIAL DE MEJORAS
    // ════════════════════════════════════════════════════════════════════════

    public List<PredioConInfo> buscarPrediosConMejoras() {
        log.info("[CatastroQuery] Predios con contribución de mejoras");
        String sql = """
                SELECT DISTINCT ON (p.pre_codigo_catastral)
                       p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                       'Cuota anual: $' || TO_CHAR(COALESCE(m.pro_cuota_anual,0),'FM999,990.00') AS extra
                FROM catastro.cat_predio p
                JOIN mejoras.cem_predios_obra m ON p.pre_id = m.pre_id
                LEFT JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id AND pp.prp_representante = 1
                LEFT JOIN gestion.ges_propietario gp ON pp.pro_id = gp.pro_id
                WHERE p.pre_estado = 1 AND m.pro_activo = 1
                ORDER BY p.pre_codigo_catastral
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  7. REGULACIÓN URBANA (IRM)
    // ════════════════════════════════════════════════════════════════════════

    public List<PredioConInfo> buscarPrediosConIRM() {
        log.info("[CatastroQuery] Predios con IRM generado");
        String sql = """
                SELECT DISTINCT ON (p.pre_codigo_catastral)
                       p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       COALESCE(i.irm_nombre_propietario,'') AS propietario,
                       'IRM: ' || TO_CHAR(i.irm_fecha_informe,'DD/MM/YYYY') AS extra
                FROM catastro.cat_predio p
                JOIN regulacion.reg_irm i ON p.pre_id = i.pre_id
                WHERE p.pre_estado = 1
                ORDER BY p.pre_codigo_catastral, i.irm_fecha_informe DESC
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  8. TRANSFERENCIAS DE DOMINIO / ALCABALAS
    // ════════════════════════════════════════════════════════════════════════

    public List<PredioConInfo> buscarPrediosConTransferencia() {
        log.info("[CatastroQuery] Predios con transferencia de dominio");
        String sql = """
                SELECT DISTINCT ON (p.pre_codigo_catastral)
                       p.pre_codigo_catastral AS clave,
                       COALESCE(p.pre_direccion_principal,'') AS direccion,
                       TRIM(CONCAT(COALESCE(gp.pro_nombre,''),' ',COALESCE(gp.pro_apellido,''))) AS propietario,
                       'Precio venta: $' || TO_CHAR(COALESCE(a.plu_precio_venta,0),'FM999,999,990.00')
                           || ' (' || TO_CHAR(a.plu_fecha_liquidacion,'DD/MM/YYYY') || ')' AS extra
                FROM catastro.cat_predio p
                JOIN plusvalia.plu_alcabala_plusvalia a ON p.pre_id = a.pre_id
                LEFT JOIN catastro.cat_propietario_predio pp ON p.pre_id = pp.pre_id AND pp.prp_representante = 1
                LEFT JOIN gestion.ges_propietario gp ON pp.pro_id = gp.pro_id
                WHERE p.pre_estado = 1
                ORDER BY p.pre_codigo_catastral, a.plu_fecha_liquidacion DESC
                LIMIT 100
                """;
        return jdbc.query(sql, INFO_MAPPER);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  9. RESUMEN GENERAL DEL CATASTRO
    // ════════════════════════════════════════════════════════════════════════

    public record ResumenCatastro(
            long totalPredios, long prediosUrbanos, long prediosRurales,
            long cuentasAgua, long establecimientosActivos,
            long prediosConDeuda, BigDecimal deudaTotal,
            long prediosDeudaAgua, BigDecimal deudaAgua
    ) {}

    public ResumenCatastro obtenerResumen() {
        log.info("[CatastroQuery] Resumen general");
        String sql = """
                SELECT
                  (SELECT COUNT(*) FROM catastro.cat_predio WHERE pre_estado=1) AS total_predios,
                  (SELECT COUNT(*) FROM catastro.cat_predio WHERE pre_estado=1 AND pre_tipo=1) AS predios_urbanos,
                  (SELECT COUNT(*) FROM catastro.cat_predio WHERE pre_estado=1 AND pre_tipo=2) AS predios_rurales,
                  (SELECT COUNT(*) FROM servicios.ser_cuenta WHERE cue_estado='A') AS cuentas_agua,
                  (SELECT COUNT(*) FROM patente.pat_establecimiento WHERE est_estado=1) AS establecimientos,
                  (SELECT COUNT(DISTINCT p.pre_codigo_catastral)
                   FROM catastro.cat_predio p
                   JOIN catastro.cat_propietario_predio pp ON p.pre_id=pp.pre_id
                   JOIN gestion.ges_propietario gp ON pp.pro_id=gp.pro_id
                   JOIN cajaunica.caj_tributo_calculo t ON t.trc_contribuyente_id=gp.pro_num_identificacion
                   WHERE p.pre_estado=1 AND t.trc_estado_cobro=2 AND t.trc_total_cobro>0) AS predios_con_deuda,
                  (SELECT COALESCE(SUM(t.trc_total_cobro),0)
                   FROM cajaunica.caj_tributo_calculo t WHERE t.trc_estado_cobro=2 AND t.trc_total_cobro>0) AS deuda_total,
                  (SELECT COUNT(DISTINCT h.heg_clave_catastral)
                   FROM determinacion.det_valor_hg h
                   JOIN cajaunica.caj_tributo_calculo t ON h.heg_ide_titulo=t.trc_numero_titulo
                   WHERE h.trb_id=43 AND t.trc_estado_cobro=2 AND t.trc_total_cobro>0
                     AND h.heg_clave_catastral NOT IN ('','0')) AS predios_deuda_agua,
                  (SELECT COALESCE(SUM(t.trc_total_cobro),0)
                   FROM determinacion.det_valor_hg h
                   JOIN cajaunica.caj_tributo_calculo t ON h.heg_ide_titulo=t.trc_numero_titulo
                   WHERE h.trb_id=43 AND t.trc_estado_cobro=2 AND t.trc_total_cobro>0) AS deuda_agua
                """;
        return jdbc.queryForObject(sql, (rs, n) -> new ResumenCatastro(
                rs.getLong("total_predios"),
                rs.getLong("predios_urbanos"),
                rs.getLong("predios_rurales"),
                rs.getLong("cuentas_agua"),
                rs.getLong("establecimientos"),
                rs.getLong("predios_con_deuda"),
                rs.getBigDecimal("deuda_total"),
                rs.getLong("predios_deuda_agua"),
                rs.getBigDecimal("deuda_agua")
        ));
    }
}
