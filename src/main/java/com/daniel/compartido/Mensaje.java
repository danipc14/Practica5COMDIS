package com.daniel.compartido;

import java.io.Serial;
import java.io.Serializable;

// mensaje de chat que viaja de un peer a otro, tiene que ser serializable para pasarlo por rmi
// no lleva la clave de canal para poder guardarlo en la conversacion sin secretos
public class Mensaje implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    // longitud maxima del texto para que no nos puedan saturar con mensajes enormes
    public static final int LONGITUD_MAXIMA = 2000;

    private String remitente;
    private String texto;
    // instante de envio en milisegundos
    private long fecha;

    // constructor vacio que piden los apuntes para los objetos serializables
    public Mensaje() {
    }

    public Mensaje(String remitente, String texto) {
        this.remitente = remitente;
        this.texto = texto;
        this.fecha = System.currentTimeMillis();
    }

    public String getRemitente() {
        return remitente;
    }

    public String getTexto() {
        return texto;
    }

    public long getFecha() {
        return fecha;
    }

    // comprobacion del formato, al deserializar no se ejecuta el constructor asi que el receptor siempre tiene que llamarlo
    public boolean esValido() {
        return remitente != null && !remitente.isBlank()
                && texto != null && !texto.isBlank()
                && texto.length() <= LONGITUD_MAXIMA;
    }

    @Override
    public String toString() {
        return remitente + ": " + texto;
    }
}
