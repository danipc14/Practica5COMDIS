package com.daniel.cliente;

import com.daniel.compartido.ExcepcionChat;
import com.daniel.compartido.IPeer;
import com.daniel.compartido.Mensaje;

import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mapa nombre -&gt; {@link Conversacion} + acceso a {@link IPeer}; envio P2P.
 *
 * <p>Recibe de {@link ClienteImpl} los eventos del servidor
 * ({@code amigoConectado}/{@code amigoDesconectado}/{@code amistadEliminada})
 * y guarda, por amigo, su referencia remota y su claveCanal. NO usa
 * {@link com.daniel.compartido.IServidor} para mensajes.</p>
 *
 * <p>(Tu compañero lo nombra {@code GestorConversaciones}; mismo rol.)</p>
 */
public class GestorConversacion {

    private final String propio;
    private final Map<String, Conversacion> conversaciones = new ConcurrentHashMap<>();

    public GestorConversacion(String propio) {
        this.propio = propio;
    }

    public String getPropio() {
        return propio;
    }

    /** devuelve la conversacion con ese amigo, creandola si no existe */
    public Conversacion getOrCreate(String amigo) {
        return conversaciones.computeIfAbsent(amigo, a -> new Conversacion(propio, a));
    }

    public Conversacion get(String amigo) {
        return conversaciones.get(amigo);
    }

    public synchronized List<Conversacion> getConversaciones() {
        return new ArrayList<>(conversaciones.values());
    }

    /** nombres de amigos que segun el servidor estan en linea (tenemos peer + claveCanal) */
    public synchronized List<String> getAmigosConectados() {
        List<String> online = new ArrayList<>();
        for (Conversacion c : conversaciones.values()) {
            if (c.estaConectado()) {
                online.add(c.getAmigo());
            }
        }
        return online;
    }

    // ---- eventos que llegan desde ClienteImpl (callbacks del servidor) ----

    /** el servidor me da el IPeer del amigo + claveCanal para hablar P2P */
    public void amigoConectado(String nombre, IPeer peer, String claveCanal) {
        getOrCreate(nombre).setConexion(peer, claveCanal);
    }

    /** el amigo se ha desconectado: olvidar peer + clave */
    public void amigoDesconectado(String nombre) {
        Conversacion c = conversaciones.get(nombre);
        if (c != null) {
            c.olvidar();
        }
    }

    /** la amistad se ha roto: quitar la conversacion por completo */
    public void amistadEliminada(String nombre) {
        conversaciones.remove(nombre);
    }

    // ---- consultas que usa PeerImpl para validar mensajes entrantes ----

    /** true si es amigo y tenemos su peer + claveCanal (esta conectado) */
    public boolean esAmigoConectado(String nombre) {
        Conversacion c = conversaciones.get(nombre);
        return c != null && c.estaConectado();
    }

    /** comprueba la claveCanal del remitente en tiempo constante */
    public boolean claveCanalCoincide(String amigo, String claveCanal) {
        Conversacion c = conversaciones.get(amigo);
        return c != null && c.claveCanalCoincide(claveCanal);
    }

    /** registra un mensaje recibido en el historial local */
    public boolean recibir(Mensaje m) {
        if (m == null) {
            return false;
        }
        getOrCreate(m.getRemitente()).anadir(m);
        return true;
    }

    // ---- envio P2P (NUNCA por el servidor) ----

    /** manda un mensaje de texto directamente al peer del amigo */
    public void enviar(String amigo, String texto) throws RemoteException, ExcepcionChat {
        Conversacion c = conversaciones.get(amigo);
        if (c == null) {
            throw new ExcepcionChat("No hay conversacion con " + amigo);
        }
        c.enviar(texto);
    }
}
