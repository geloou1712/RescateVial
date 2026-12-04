package com.example.rescatevial.support;

import com.example.rescatevial.repositories.CuentaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// Las pruebas aisladas de cada módulo simulan solo la nueva puerta de cuenta.
// La validación de seguridad real se prueba por separado y con PostgreSQL local.
public abstract class CuentaAutorizadaTest {
    @MockitoBean CuentaRepository cuentasActuales;
    @BeforeEach void cuentaVigente() {
        when(cuentasActuales.cuentaActivaConRol(anyInt(),anyString())).thenReturn(true);
    }
}
