package com.duoc.rutalimpia.flota.evento;

// si la cola no responde, el evento se pierde y queda en el log,
// pero el cambio de estado del camion se guarda igual
public interface PublicadorEventos {

    void publicar(EventoFlota evento);
}
