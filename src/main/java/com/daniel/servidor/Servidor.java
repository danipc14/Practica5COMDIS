package com.daniel.servidor;

import com.daniel.compartido.IServidor;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.rmi.Naming;
import java.rmi.registry.LocateRegistry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Scanner;

// clase principal del servidor del chat
// uso: java com.daniel.servidor.Servidor [ip_de_esta_maquina]   (si no se pasa, se pregunta por terminal)
public class Servidor {

    // fichero de la base de datos, se crea en la carpeta desde la que se lanza el servidor
    private static final String FICHERO_BD = "chat.db";

    public static void main(String[] args) {
        // la ip del servidor va dentro del stub que reciben los clientes, si se queda en localhost
        // los clientes de otras maquinas no pueden llegar, por eso la pedimos como en la practica 4
        String ip;
        if (args.length > 0) {
            ip = args[0];
        } else {
            System.out.println("IPs de esta maquina: " + ipsLocales());
            System.out.print("IP de esta maquina (Enter = localhost): ");
            Scanner sc = new Scanner(System.in);
            // si no hay entrada (por ejemplo lanzado sin terminal) usamos localhost
            ip = sc.hasNextLine() ? sc.nextLine().trim() : "";
            if (ip.isEmpty()) ip = "localhost";
        }
        System.setProperty("java.rmi.server.hostname", ip);
        // si un cliente no responde a un callback en 5 s se da por caido, asi nadie puede dejar colgado al servidor
        System.setProperty("sun.rmi.transport.tcp.responseTimeout", "5000");
        // limites a lo que se deserializa, para que no nos tiren el servidor mandando objetos enormes
        System.setProperty("jdk.serialFilter", "maxdepth=20;maxrefs=1000;maxarray=10000;maxbytes=100000");

        try {
            BaseDatos bd = new BaseDatos(FICHERO_BD);
            // cerramos la bd al parar el servidor con ctrl+c
            Runtime.getRuntime().addShutdownHook(new Thread(bd::cerrar));

            // iniciamos el registro rmi en el puerto 1099
            try {
                LocateRegistry.createRegistry(IServidor.PUERTO_REGISTRO);
            } catch (Exception ignored) {
                // si el registro ya estaba creado no hacemos nada
            }
            // crear el objeto remoto
            ServidorImpl objetoRemoto = new ServidorImpl(bd);
            // construir url y registrar el objeto en el registro rmi
            String url = "rmi://localhost:" + IServidor.PUERTO_REGISTRO + "/" + IServidor.NOMBRE_SERVICIO;
            Naming.rebind(url, objetoRemoto);
            System.out.println("Servidor del chat esperando peticiones en: " + url);
            System.out.println("Los clientes deben conectarse a la IP " + ip);
        } catch (Exception e) { // capturamos cualquier excepcion y mostramos el error
            System.err.println("Error al arrancar el servidor:");
            e.printStackTrace();
        }
    }

    // ips v4 de las tarjetas de red activas (sin la de loopback), para saber cual escribir
    private static List<String> ipsLocales() {
        List<String> ips = new ArrayList<>();
        try {
            for (NetworkInterface red : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!red.isUp() || red.isLoopback()) continue;
                for (InetAddress dir : Collections.list(red.getInetAddresses())) {
                    if (dir instanceof Inet4Address) ips.add(dir.getHostAddress());
                }
            }
        } catch (Exception ignored) {
            // si no se pueden leer las interfaces simplemente no mostramos ninguna
        }
        return ips;
    }
}
