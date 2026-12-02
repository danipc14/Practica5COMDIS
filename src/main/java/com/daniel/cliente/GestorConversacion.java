package com.daniel.cliente;

import com.daniel.compartido.ExcepcionChat;
import com.daniel.compartido.IPeer;
import com.daniel.compartido.Mensaje;

import java.rmi.RemoteException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// todas las conversaciones del cliente, una por amigo
// aplica los avisos del servidor a la conversacion de cada amigo y es lo que consulta PeerImpl para validar mensajes
public class GestorConversacion {

    private final String propio;
    private final Map<String, Conversacion> conversaciones = new ConcurrentHashMap<>();

    public GestorConversacion(String propio) {
        this.propio = propio;
    }

    // devuelve la conversacion con ese amigo y la crea si no existe
    public Conversacion getOrCreate(String amigo) {
        return conversaciones.computeIfAbsent(amigo, a -> new Conversacion(propio, a));
    }

    public Conversacion get(String amigo) {
        return conversaciones.get(amigo);
    }

    // el servidor nos da el peer del amigo y la clave de canal para hablarle
    public void amigoConectado(String nombre, IPeer peer, String claveCanal) {
        getOrCreate(nombre).setConexion(peer, claveCanal);
    }

    // el amigo se ha desconectado, olvidamos su peer y su clave
    public void amigoDesconectado(String nombre) {
        Conversacion c = conversaciones.get(nombre);
        if (c != null) {
            c.olvidar();
        }
    }

    // ya no somos amigos, quitamos la conversacion entera
    public void amistadEliminada(String nombre) {
        conversaciones.remove(nombre);
    }

    // true si es un amigo conectado (tenemos su peer y su clave)
    public boolean esAmigoConectado(String nombre) {
        Conversacion c = conversaciones.get(nombre);
        return c != null && c.estaConectado();
    }

    // comprueba la clave de canal del remitente
    public boolean claveCanalCoincide(String amigo, String claveCanal) {
        Conversacion c = conversaciones.get(amigo);
        return c != null && c.claveCanalCoincide(claveCanal);
    }

    // guarda un mensaje recibido en la conversacion de su remitente
    public boolean recibir(Mensaje m) {
        if (m == null) {
            return false;
        }
        getOrCreate(m.getRemitente()).anadir(m);
        return true;
    }

    // manda un mensaje directamente al peer del amigo
    public void enviar(String amigo, String texto) throws RemoteException, ExcepcionChat {
        Conversacion c = conversaciones.get(amigo);
        if (c == null) {
            throw new ExcepcionChat("No hay conversacion con " + amigo);
        }
        c.enviar(texto);
    }
}
