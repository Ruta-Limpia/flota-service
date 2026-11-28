package com.duoc.rutalimpia.flota.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.duoc.rutalimpia.flota.security.JwtUtil;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.sql.init.mode=always")
@Transactional
class CamionApiIntegracionTest {

    private static final String CLAVE_INTERNA = "rl-internal-dev";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtUtil jwtUtil;

    private String bearer(Long id, String rol) {
        return "Bearer " + jwtUtil.generarToken(id, rol.toLowerCase() + "@rutalimpia.cl", rol);
    }

    @Test
    void saludDelServicioEsPublica() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void listarSinTokenDevuelve401() throws Exception {
        mockMvc.perform(get("/api/v1/camiones"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminListaLosCamionesSemilla() throws Exception {
        mockMvc.perform(get("/api/v1/camiones").header(HttpHeaders.AUTHORIZATION, bearer(1L, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));
    }

    @Test
    void conductorNoPuedeListarTodosLosCamiones() throws Exception {
        mockMvc.perform(get("/api/v1/camiones").header(HttpHeaders.AUTHORIZATION, bearer(2L, "CONDUCTOR")))
                .andExpect(status().isForbidden());
    }

    @Test
    void conductorVeSuCamionAsignado() throws Exception {
        mockMvc.perform(get("/api/v1/camiones/mi-camion").header(HttpHeaders.AUTHORIZATION, bearer(2L, "CONDUCTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patente").value("RLAB12"));
    }

    @Test
    void conductorSinCamionRecibe404() throws Exception {
        mockMvc.perform(get("/api/v1/camiones/mi-camion").header(HttpHeaders.AUTHORIZATION, bearer(99L, "CONDUCTOR")))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminCreaUnCamionDisponible() throws Exception {
        String cuerpo = """
                {"patente":"RLZZ99","modelo":"Isuzu","capacidadParadas":12,"tiposResiduo":["VIDRIO"]}
                """;
        mockMvc.perform(post("/api/v1/camiones")
                        .header(HttpHeaders.AUTHORIZATION, bearer(1L, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.patente").value("RLZZ99"))
                .andExpect(jsonPath("$.estado").value("DISPONIBLE"));
    }

    @Test
    void crearConPatenteRepetidaFalla() throws Exception {
        String cuerpo = """
                {"patente":"RLAB12","modelo":"Otro","capacidadParadas":10,"tiposResiduo":["METAL"]}
                """;
        mockMvc.perform(post("/api/v1/camiones")
                        .header(HttpHeaders.AUTHORIZATION, bearer(1L, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void crearConPatenteInvalidaDevuelve400() throws Exception {
        String cuerpo = """
                {"patente":"abc","capacidadParadas":10,"tiposResiduo":["METAL"]}
                """;
        mockMvc.perform(post("/api/v1/camiones")
                        .header(HttpHeaders.AUTHORIZATION, bearer(1L, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminCambiaElEstadoDeUnCamion() throws Exception {
        mockMvc.perform(patch("/api/v1/camiones/2/estado")
                        .header(HttpHeaders.AUTHORIZATION, bearer(1L, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"EN_RUTA\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("EN_RUTA"));
    }

    @Test
    void adminEliminaUnCamionYLuegoNoExiste() throws Exception {
        mockMvc.perform(delete("/api/v1/camiones/3").header(HttpHeaders.AUTHORIZATION, bearer(1L, "ADMIN")))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/camiones/3").header(HttpHeaders.AUTHORIZATION, bearer(1L, "ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void endpointInternoExigeLaClaveInterna() throws Exception {
        mockMvc.perform(get("/api/v1/internal/camiones/disponibles").param("tipoResiduo", "PLASTICO"))
                .andExpect(status().isForbidden());
    }

    @Test
    void endpointInternoConClaveResponde() throws Exception {
        mockMvc.perform(get("/api/v1/internal/camiones/disponibles")
                        .param("tipoResiduo", "PLASTICO")
                        .header("X-Internal-Key", CLAVE_INTERNA))
                .andExpect(status().isOk());
    }
}
