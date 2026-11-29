package com.daniel.servidor;

import com.daniel.compartido.ICliente;
import com.daniel.compartido.IPeer;

import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

// guarda las sesiones abiertas: que token tiene cada usuario conectado y sus referencias remotas
// un usuario solo puede tener una sesion, por eso hay dos mapas (por token y por nombre)
// los metodos son synchronized para que los dos mapas siempre esten de acuerdo aunque llamen varios hilos rmi
public class GestorSesiones {

    // accion que se hace sobre el callback de un cliente, puede fallar si el cliente se ha caido
    public interface Aviso {
        void ejecutar(ICliente cliente) throws RemoteException;
    }

    // datos de un usuario conectado
    public static class Sesion {
        private final String usuario;
        private final String token;
        private final ICliente cliente;
        private final IPeer peer;
        // hilo propio para los callbacks de este cliente, asi si uno tarda o no responde no bloquea al resto
        // y ademas los avisos le llegan en el mismo orden en que se mandan
        private final ExecutorService hiloAvisos = Executors.newSingleThreadExecutor();
        private final Consumer<Sesion> alFallar;

        private Sesion(String usuario, String token, ICliente cliente, IPeer peer, Consumer<Sesion> alFallar) {
            this.usuario = usuario;
            this.token = token;
            this.cliente = cliente;
            this.peer = peer;
            this.alFallar = alFallar;
        }

        public String getUsuario() {
            return usuario;
        }

        public String getToken() {
            return token;
        }

        public ICliente getCliente() {
            return cliente;
        }

        public IPeer getPeer() {
            return peer;
        }

        // manda un callback al cliente en su hilo, si falla damos el cliente por caido
        public void avisar(Aviso aviso) {
            avisarYEsperar(aviso);
        }

        /**
         * Como {@link #avisar} pero devuelve un {@link java.util.concurrent.Future} para poder
         * <b>esperar a que el callback se haya entregado</b> (orden estricto). Mantiene FIFO por cliente.
         */
        public java.util.concurrent.Future<?> avisarYEsperar(Aviso aviso) {
            try {
                return hiloAvisos.submit(() -> {
                    try {
                        aviso.ejecutar(cliente);
                    } catch (RemoteException e) {
                        System.out.println("No se pudo avisar a " + usuario + ", se cierra su sesion");
                        alFallar.accept(this);
                    } catch (RuntimeException e) {
                        // un cliente malicioso podria lanzar cualquier cosa, no dejamos que tire el hilo
                        System.out.println("Error en el callback de " + usuario + ": " + e);
                    }
                });
            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                // la sesion ya esta cerrada, no hay que avisar a nadie
                return java.util.concurrent.CompletableFuture.completedFuture(null);
            }
        }

        private void cerrar() {
            hiloAvisos.shutdown();
        }
    }

    private final Map<String, Sesion> porToken = new HashMap<>();
    private final Map<String, Sesion> porUsuario = new HashMap<>();

    // lo que hay que hacer cuando un callback falla (lo pone ServidorImpl para cerrar la sesion y avisar a los amigos)
    private final Consumer<Sesion> alFallar;

    public GestorSesiones(Consumer<Sesion> alFallar) {
        this.alFallar = alFallar;
    }

    // crea la sesion con un token nuevo, devuelve null si el usuario ya tenia una
    public synchronized Sesion crear(String usuario, ICliente cliente, IPeer peer) {
        if (porUsuario.containsKey(usuario)) {
            return null;
        }
        Sesion sesion = new Sesion(usuario, Seguridad.generarToken(), cliente, peer, alFallar);
        porToken.put(sesion.getToken(), sesion);
        porUsuario.put(usuario, sesion);
        return sesion;
    }

    // devuelve la sesion del token o null si no es valido, es lo que se comprueba en todas las operaciones
    public synchronized Sesion porToken(String token) {
        return token == null ? null : porToken.get(token);
    }

    // sesion de un usuario o null si no esta conectado
    public synchronized Sesion porUsuario(String usuario) {
        return usuario == null ? null : porUsuario.get(usuario);
    }

    // quita la sesion, devuelve false si ya estaba quitada (asi no avisamos dos veces de la desconexion)
    public synchronized boolean eliminar(Sesion sesion) {
        // comprobamos que es la misma sesion y no una nueva del mismo usuario
        if (porToken.get(sesion.getToken()) != sesion) {
            return false;
        }
        porToken.remove(sesion.getToken());
        porUsuario.remove(sesion.getUsuario());
        sesion.cerrar();
        return true;
    }

    // copia de las sesiones abiertas para recorrerlas sin bloquear el gestor (la usa el hilo de ping)
    public synchronized List<Sesion> todas() {
        return new ArrayList<>(porToken.values());
    }
}
