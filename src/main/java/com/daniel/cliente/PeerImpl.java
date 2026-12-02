package com.daniel.cliente;

import com.daniel.compartido.ExcepcionChat;
import com.daniel.compartido.IPeer;
import com.daniel.compartido.Mensaje;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

// objeto remoto del cliente que recibe los mensajes de sus amigos directamente, sin pasar por el servidor
// valida cada mensaje y si algo falla lo descarta, asi nadie puede hacerse pasar por otro
public class PeerImpl extends UnicastRemoteObject implements IPeer {

    private final Cliente cliente;

    // se exporta en el puerto indicado (0 = uno libre cualquiera)
    public PeerImpl(Cliente cliente, int puerto) throws RemoteException {
        super(puerto);
        this.cliente = cliente;
    }

    @Override
    public void recibirMensaje(Mensaje mensaje, String claveCanal) throws RemoteException, ExcepcionChat {
        // formato del mensaje
        if (mensaje == null || !mensaje.esValido()) {
            throw new ExcepcionChat("Mensaje invalido");
        }
        String remitente = mensaje.getRemitente();

        // nadie puede mandarnos un mensaje con nuestro propio nombre
        if (remitente.equalsIgnoreCase(cliente.getUsuario())) {
            throw new ExcepcionChat("Remitente no valido");
        }

        GestorConversacion gestor = cliente.getGestor();
        if (gestor == null) {
            throw new ExcepcionChat("No hay sesion activa");
        }

        // el remitente tiene que ser un amigo conectado
        if (!gestor.esAmigoConectado(remitente)) {
            throw new ExcepcionChat("Remitente no es un amigo conectado");
        }

        // la clave de canal tiene que ser la de esa pareja
        if (!gestor.claveCanalCoincide(remitente, claveCanal)) {
            throw new ExcepcionChat("Clave de canal incorrecta");
        }

        // mensaje valido, lo guardamos y lo mostramos en la ventana
        gestor.recibir(mensaje);
        cliente.notificarMensajeRecibido(mensaje);
    }
}
