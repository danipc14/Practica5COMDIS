package com.daniel.cliente;

import com.daniel.compartido.ExcepcionChat;
import com.daniel.compartido.IPeer;
import com.daniel.compartido.Mensaje;

import java.nio.charset.StandardCharsets;
import java.rmi.RemoteException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * Historial local de una conversacion con un amigo y lo necesario para hablar
 * con el de forma <b>P2P directa</b> (nunca por el servidor).
 *
 * <p>Guarda la referencia remota {@link IPeer} del amigo y la <b>claveCanal</b>
 * secreta que el servidor ha dado a ambos para autenticar sus mensajes.</p>
 */
public class Conversacion {

    private final String propio;      // mi nombre de usuario
    private final String amigo;       // con quien hablo
    private final List<Mensaje> historial = new ArrayList<>();

    private volatile IPeer peer;      // referencia remota RMI del amigo (null si offline)
    private volatile String claveCanal; // secreto por pareja (null si no conectado)

    public Conversacion(String propio, String amigo) {
        this.propio = propio;
        this.amigo = amigo;
    }

    public Conversacion(String propio, String amigo, IPeer peer, String claveCanal) {
        this(propio, amigo);
        this.peer = peer;
        this.claveCanal = claveCanal;
    }

    public String getPropio() {
        return propio;
    }

    public String getAmigo() {
        return amigo;
    }

    /** copia del historial local (mensajes enviados + recibidos) */
    public synchronized List<Mensaje> getHistorial() {
        return new ArrayList<>(historial);
    }

    /** true si hay referencia remota + claveCanal y el amigo esta (segun el servidor) en linea */
    public boolean estaConectado() {
        return peer != null && claveCanal != null;
    }

    public IPeer getPeer() {
        return peer;
    }

    /** el servidor nos avisa de que el amigo esta en linea y nos da su IPeer + claveCanal */
    public synchronized void setConexion(IPeer peer, String claveCanal) {
        this.peer = peer;
        this.claveCanal = claveCanal;
    }

    /** el amigo se ha desconectado o la amistad se ha roto: olvidamos peer y clave */
    public synchronized void olvidar() {
        this.peer = null;
        this.claveCanal = null;
    }

    /** comparacion en tiempo constante de la claveCanal */
    public synchronized boolean claveCanalCoincide(String clave) {
        if (this.claveCanal == null || clave == null) {
            return false;
        }
        return MessageDigest.isEqual(
                this.claveCanal.getBytes(StandardCharsets.UTF_8),
                clave.getBytes(StandardCharsets.UTF_8));
    }

    /** anade un mensaje (recibido o enviado por mi) al historial local */
    public synchronized void anadir(Mensaje m) {
        if (m != null) {
            historial.add(m);
        }
    }

    /**
     * Envia un mensaje <b>directamente al peer del amigo</b> con mi nombre y la claveCanal.
     * NUNCA pasa por {@link com.daniel.compartido.IServidor}. Tras enviar OK, registra el propio.
     */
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
        // llamada RMI cliente -> cliente, sin intermediario
        p.recibirMensaje(m, clave);
        synchronized (this) {
            historial.add(m); // solo lo anado tras un envio correcto
        }
    }
}
