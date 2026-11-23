package com.daniel.compartido;

import java.io.Serial;

// error de la aplicacion (token invalido, usuario inexistente, datos incorrectos...)
// la separamos de RemoteException para distinguir cuando el servidor rechaza algo de cuando se cae la red
// los mensajes no deben dar informacion sensible, en el login se dice "usuario o contraseña incorrectos" sin decir cual
public class ExcepcionChat extends Exception {

    @Serial
    private static final long serialVersionUID = 1L;

    public ExcepcionChat(String mensaje) {
        super(mensaje);
    }
}
