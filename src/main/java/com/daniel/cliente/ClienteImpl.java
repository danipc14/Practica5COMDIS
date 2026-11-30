package com.daniel.cliente;

import com.daniel.compartido.ICliente;
import com.daniel.compartido.IPeer;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

/**
 * Objeto RMI <b>del cliente</b> que recibe los <b>callbacks del servidor</b> ({@link ICliente}).
 *
 * <p>Presencia (amigo conectado/desconectado), amistad (nueva solicitud, nuevo amigo,
 * amistad eliminada) y {@code ping} de vida. NO se reenvia este objeto a otros clientes.
 * Toda actualizacion de la GUI se remarshaliza al EDT con {@link Cliente}.</p>
 */
public class ClienteImpl extends UnicastRemoteObject implements ICliente {

    private final Cliente cliente;

    /** @param puerto puerto TCP en el que se exporta el callback (0 = anonimo; fijo mejor para firewalls) */
    public ClienteImpl(Cliente cliente, int puerto) throws RemoteException {
        super(puerto);
        this.cliente = cliente;
    }

    /**
     * Un amigo esta en linea: le dan su {@link IPeer} y una claveCanal nueva a ambos.
     * Se llama al conectarse un amigo y, al hacer login, por cada amigo ya conectado.
     */
    @Override
    public void amigoConectado(String nombre, IPeer peer, String claveCanal) throws RemoteException {
        GestorConversacion gestor = cliente.getGestor();
        if (gestor != null) {
            gestor.amigoConectado(nombre, peer, claveCanal);
        }
        cliente.actualizarPresencia();
        cliente.avisar(nombre + " esta en linea.");
    }

    /** Un amigo se ha desconectado: olvidar su peer y su claveCanal. */
    @Override
    public void amigoDesconectado(String nombre) throws RemoteException {
        GestorConversacion gestor = cliente.getGestor();
        if (gestor != null) {
            gestor.amigoDesconectado(nombre);
        }
        cliente.actualizarPresencia();
        cliente.avisar(nombre + " se ha desconectado.");
    }

    /** Alguien le ha mandado una solicitud de amistad: hay que preguntar al usuario. */
    @Override
    public void nuevaSolicitud(String origen) throws RemoteException {
        cliente.solicitudNueva(origen);
    }

    /** Una solicitud ha sido aceptada: nuevo amigo (biyectivo). Si esta conectado, llega amigoConectado. */
    @Override
    public void nuevoAmigo(String nombre) throws RemoteException {
        cliente.actualizarPresencia();
        cliente.avisar("Ahora eres amigo de " + nombre + ".");
    }

    /** Se ha eliminado una amistad en ambos sentidos: dejamos de aceptar mensajes de ese usuario. */
    @Override
    public void amistadEliminada(String nombre) throws RemoteException {
        GestorConversacion gestor = cliente.getGestor();
        if (gestor != null) {
            gestor.amistadEliminada(nombre);
        }
        cliente.actualizarPresencia();
        cliente.avisar(nombre + " ya no es tu amigo.");
    }

    /** El servidor comprueba periodicamente que seguimos vivos. NO-OP inmediato; NUNCA bloquear. */
    @Override
    public void ping() throws RemoteException {
        // no hacemos nada; el servidor solo necesita que respondamos
    }
}
