package com.daniel.compartido;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * Snapshot devuelto por {@code IServidor.loginDetallado}/{@code loginSinClave}.
 *
 * <p>Ademas de los callbacks {@code ICliente.amigoConectado}, da al recien llegado una
 * lista <b>unica</b> de quien esta en linea en este instante, sus solicitudes pendientes
 * y si el servidor filtra por amistad. Los callbacks siguen llegando (idempotentes).</p>
 */
public record ResultadoLogin(
        String token,                     // token de sesion (igual que login -> String)
        List<String> online,              // usuarios conectados visibles en este instante
        List<String> solicitudesPendientes, // origenes de solicitudes de amistad pendientes
        boolean soloAmigos                // true = notificacion solo a amigos (b/c); false = a todos (a)
) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public ResultadoLogin {
        online = online == null ? List.of() : List.copyOf(online);
        solicitudesPendientes = solicitudesPendientes == null ? List.of() : List.copyOf(solicitudesPendientes);
    }
}
