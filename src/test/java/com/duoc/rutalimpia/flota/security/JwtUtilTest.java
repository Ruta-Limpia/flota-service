package com.duoc.rutalimpia.flota.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class JwtUtilTest {

    private static final String SECRETO = "rutalimpia-secreto-super-largo-de-32-chars-minimo";

    private final JwtUtil jwtUtil = new JwtUtil(SECRETO, 60);

    @Test
    void tokenGeneradoEsValidoYGuardaIdYRol() {
        String token = jwtUtil.generarToken(7L, "admin@rutalimpia.cl", "ADMIN");

        assertTrue(jwtUtil.esValido(token));
        assertEquals(7L, jwtUtil.obtenerUsuarioId(token));
        assertEquals("ADMIN", jwtUtil.obtenerRol(token));
    }

    @Test
    void tokenFirmadoConOtroSecretoNoEsValido() {
        JwtUtil otro = new JwtUtil("otro-secreto-distinto-de-32-caracteres-o-mas!!", 60);

        assertFalse(jwtUtil.esValido(otro.generarToken(1L, "x@x.cl", "ADMIN")));
    }

    @Test
    void tokenExpiradoNoEsValido() {
        JwtUtil expirado = new JwtUtil(SECRETO, -1);

        assertFalse(jwtUtil.esValido(expirado.generarToken(1L, "x@x.cl", "ADMIN")));
    }

    @Test
    void textoQueNoEsUnTokenNoEsValido() {
        assertFalse(jwtUtil.esValido("esto-no-es-un-jwt"));
    }
}
