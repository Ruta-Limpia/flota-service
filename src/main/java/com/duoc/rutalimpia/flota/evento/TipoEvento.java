package com.duoc.rutalimpia.flota.evento;

public enum TipoEvento {
    // el camion paso a MANTENCION o FUERA_SERVICIO: la Lambda avisa por correo
    CAMION_NO_DISPONIBLE,
    // cualquier otro cambio de estado: solo queda en el log de la Lambda
    CAMION_ESTADO_CAMBIADO
}
