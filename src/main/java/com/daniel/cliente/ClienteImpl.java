package com.daniel.cliente;

import com.daniel.compartido.ICliente;
import com.daniel.compartido.IPeer;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

// objeto remoto del cliente que recibe los avisos del servidor (callbacks)
// solo lo conoce el servidor, nunca se reenvia a otros clientes
public class ClienteImpl extends UnicastRemoteObject implements ICliente {

    private final Cliente cliente;

    // se exporta en el puerto indicado (0 = uno libre cualquiera)
    public ClienteImpl(Cliente cliente, int puerto) throws RemoteException {
        super(puerto);
        this.cliente = cliente;
    }

    // un amigo esta en linea, guardamos su peer y la clave de canal para poder escribirle
    @Override
    public void amigoConectado(String nombre, IPeer peer, String claveCanal) throws RemoteException {
        GestorConversacion gestor = cliente.getGestor();
        if (gestor != null) {
            gestor.amigoConectado(nombre, peer, claveCanal);
        }
        cliente.actualizarPresencia();
        cliente.avisar(nombre + " esta en linea.");
    }

    // un amigo se ha desconectado, olvidamos su peer y su clave
    @Override
    public void amigoDesconectado(String nombre) throws RemoteException {
        GestorConversacion gestor = cliente.getGestor();
        if (gestor != null) {
            gestor.amigoDesconectado(nombre);
        }
        cliente.actualizarPresencia();
        cliente.avisar(nombre + " se ha desconectado.");
    }

    // alguien nos ha mandado una solicitud de amistad
    @Override
    public void nuevaSolicitud(String origen) throws RemoteException {
        cliente.solicitudNueva(origen);
    }

    // se ha aceptado una solicitud, si el amigo esta conectado despues llega amigoConectado
    @Override
    public void nuevoAmigo(String nombre) throws RemoteException {
        cliente.actualizarPresencia();
        cliente.avisar("Ahora eres amigo de " + nombre + ".");
    }

    // se ha eliminado la amistad, borramos la conversacion y dejamos de aceptar sus mensajes
    @Override
    public void amistadEliminada(String nombre) throws RemoteException {
        GestorConversacion gestor = cliente.getGestor();
        if (gestor != null) {
            gestor.amistadEliminada(nombre);
        }
        cliente.actualizarPresencia();
        cliente.avisar(nombre + " ya no es tu amigo.");
    }

    // el servidor lo llama para ver si seguimos vivos, basta con responder
    @Override
    public void ping() throws RemoteException {
        // no hacemos nada
    }
}
