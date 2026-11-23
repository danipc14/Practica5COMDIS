package com.daniel.compartido;

import java.rmi.Remote;
import java.rmi.RemoteException;

// interfaz de callback, el servidor la usa para avisar al cliente de eventos
// solo la conoce el servidor, nunca se reenvia a otros clientes porque por aqui viajan las claves de canal
public interface ICliente extends Remote {

    // un amigo esta en linea, se llama cuando se conecta y al hacer login por cada amigo que ya estaba conectado
    // claveCanal es un secreto aleatorio que genera el servidor para esta pareja y sirve para autenticar sus mensajes
    void amigoConectado(String nombre, IPeer peer, String claveCanal) throws RemoteException;

    // un amigo se ha desconectado, hay que olvidar su peer y su clave
    void amigoDesconectado(String nombre) throws RemoteException;

    // alguien le ha mandado una solicitud de amistad
    void nuevaSolicitud(String origen) throws RemoteException;

    // se ha aceptado una solicitud, si el amigo esta conectado despues llega tambien amigoConectado
    void nuevoAmigo(String nombre) throws RemoteException;

    // se ha eliminado una amistad, dejamos de aceptar mensajes de ese usuario
    void amistadEliminada(String nombre) throws RemoteException;

    // el servidor lo llama cada cierto tiempo para detectar clientes caidos sin logout
    void ping() throws RemoteException;
}
