package com.daniel.cliente;

import com.daniel.compartido.ExcepcionChat;
import com.daniel.compartido.IPeer;
import com.daniel.compartido.Mensaje;

import java.nio.charset.StandardCharsets;
import java.rmi.RemoteException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

// conversacion con un amigo: el historial de mensajes y lo necesario para escribirle por p2p
// guarda el peer del amigo y la clave de canal que el servidor ha dado a los dos
public class Conversacion {

    private final String propio;      // mi nombre de usuario
    private final String amigo;       // con quien hablo
    private final List<Mensaje> historial = new ArrayList<>();

    private volatile IPeer peer;      // stub del peer del amigo, null si no esta conectado
    private volatile String claveCanal; // clave de la pareja, null si no esta conectado

    public Conversacion(String propio, String amigo) {
        this.propio = propio;
        this.amigo = amigo;
    }

    public String getAmigo() {
        return amigo;
    }

    // copia del historial (mensajes enviados y recibidos)
    public synchronized List<Mensaje> getHistorial() {
        return new ArrayList<>(historial);
    }

    // true si tenemos el peer y la clave del amigo, es decir si esta conectado
    public boolean estaConectado() {
        return peer != null && claveCanal != null;
    }

    public IPeer getPeer() {
        return peer;
    }

    // guarda el peer y la clave que llegan con amigoConectado
    public synchronized void setConexion(IPeer peer, String claveCanal) {
        this.peer = peer;
        this.claveCanal = claveCanal;
    }

    // el amigo se ha desconectado, olvidamos su peer y su clave
    public synchronized void olvidar() {
        this.peer = null;
        this.claveCanal = null;
    }

    // compara la clave de un mensaje recibido con la nuestra en tiempo constante
    public synchronized boolean claveCanalCoincide(String clave) {
        if (this.claveCanal == null || clave == null) {
            return false;
        }
        return MessageDigest.isEqual(
                this.claveCanal.getBytes(StandardCharsets.UTF_8),
                clave.getBytes(StandardCharsets.UTF_8));
    }

    // anade un mensaje recibido al historial
    public synchronized void anadir(Mensaje m) {
        if (m != null) {
            historial.add(m);
        }
    }

    // envia un mensaje directamente al peer del amigo con la clave de canal, nunca pasa por el servidor
    public void enviar(String texto) throws RemoteException, ExcepcionChat {
        IPeer p;
        String clave;
        synchronized (this) {
            p = this.peer;
            clave = this.claveCanal;
        }
        if (p == null || clave == null) {
            throw new ExcepcionChat("El amigo " + amigo + " no esta conectado");
        }
        Mensaje m = new Mensaje(propio, texto);
        if (!m.esValido()) {
            throw new ExcepcionChat("Mensaje invalido (vacio o demasiado largo; maximo "
                    + Mensaje.LONGITUD_MAXIMA + ")");
        }
        // llamada rmi de cliente a cliente
        p.recibirMensaje(m, clave);
        synchronized (this) {
            historial.add(m); // solo lo guardamos si se ha enviado bien
        }
    }
}
