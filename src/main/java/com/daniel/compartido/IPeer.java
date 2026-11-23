package com.daniel.compartido;

import java.rmi.Remote;
import java.rmi.RemoteException;

// interfaz p2p entre clientes, es la unica via por la que viajan los mensajes
// no tiene getNombre ni getClave, quien la reciba solo puede mandar mensajes si conoce la clave de canal
public interface IPeer extends Remote {

    // recibe un mensaje de un amigo, el receptor tiene que comprobar que el remitente es un amigo conectado,
    // que la clave de canal coincide con la que le dio el servidor y que el mensaje es valido
    // si algo falla se descarta y se lanza ExcepcionChat, asi nadie puede hacerse pasar por otro
    void recibirMensaje(Mensaje mensaje, String claveCanal) throws RemoteException, ExcepcionChat;
}
