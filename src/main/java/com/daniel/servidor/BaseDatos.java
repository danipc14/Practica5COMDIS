package com.daniel.servidor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

// acceso a la base de datos: usuarios, amistades y solicitudes pendientes
// usamos una sola conexion y todos los metodos son synchronized porque rmi llama desde varios hilos a la vez
// todas las consultas van con PreparedStatement para que no se pueda hacer sql injection con los nombres
public class BaseDatos {

    // usuarios que se crean la primera vez para probar, todos con la misma clave
    private static final String[] USUARIOS_PRUEBA = {"ana", "luis", "marta", "pedro"};
    private static final String CLAVE_PRUEBA = "123456";

    // hash y sal de un usuario, lo que hace falta para comprobar su clave en el login
    public record Credenciales(String hash, String sal) {
    }

    private final Connection conexion;

    // abre (o crea si no existe) el fichero de la bd, crea las tablas y si esta vacia mete los datos de prueba
    public BaseDatos(String fichero) throws SQLException, IOException {
        conexion = DriverManager.getConnection("jdbc:sqlite:" + fichero);
        try (Statement st = conexion.createStatement()) {
            // sqlite no comprueba las claves foraneas si no se activa en cada conexion
            st.execute("PRAGMA foreign_keys = ON");
        }
        ejecutarScript("/bd/esquema.sql");
        if (estaVacia()) {
            cargarDatosIniciales();
        }
    }


    // inserta un usuario nuevo, devuelve false si ya existia
    public synchronized boolean registrarUsuario(String nombre, String hash, String sal) throws SQLException {
        String sql = "INSERT OR IGNORE INTO usuarios (nombre, hash, sal) VALUES (?, ?, ?)";
        try (PreparedStatement ps = conexion.prepareStatement(sql)) {
            ps.setString(1, nombre);
            ps.setString(2, hash);
            ps.setString(3, sal);
            return ps.executeUpdate() == 1;
        }
    }

    public synchronized boolean existeUsuario(String nombre) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement("SELECT 1 FROM usuarios WHERE nombre = ?")) {
            ps.setString(1, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    // devuelve el hash y la sal del usuario, o null si no existe
    public synchronized Credenciales getCredenciales(String nombre) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement("SELECT hash, sal FROM usuarios WHERE nombre = ?")) {
            ps.setString(1, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Credenciales(rs.getString("hash"), rs.getString("sal")) : null;
            }
        }
    }

    public synchronized void actualizarClave(String nombre, String hash, String sal) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement("UPDATE usuarios SET hash = ?, sal = ? WHERE nombre = ?")) {
            ps.setString(1, hash);
            ps.setString(2, sal);
            ps.setString(3, nombre);
            ps.executeUpdate();
        }
    }


    // amigos de un usuario, como guardamos cada pareja una vez hay que mirar las dos columnas
    public synchronized List<String> getAmigos(String nombre) throws SQLException {
        String sql = "SELECT usuario2 FROM amistades WHERE usuario1 = ? "
                + "UNION SELECT usuario1 FROM amistades WHERE usuario2 = ? ORDER BY 1";
        try (PreparedStatement ps = conexion.prepareStatement(sql)) {
            ps.setString(1, nombre);
            ps.setString(2, nombre);
            return leerLista(ps);
        }
    }

    public synchronized boolean sonAmigos(String a, String b) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "SELECT 1 FROM amistades WHERE usuario1 = ? AND usuario2 = ?")) {
            ps.setString(1, menor(a, b));
            ps.setString(2, mayor(a, b));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    // borra la amistad, devuelve false si no eran amigos
    public synchronized boolean eliminarAmistad(String a, String b) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "DELETE FROM amistades WHERE usuario1 = ? AND usuario2 = ?")) {
            ps.setString(1, menor(a, b));
            ps.setString(2, mayor(a, b));
            return ps.executeUpdate() == 1;
        }
    }


    // guarda una solicitud de origen a destino, devuelve false si ya estaba
    public synchronized boolean anadirSolicitud(String origen, String destino) throws SQLException {
        String sql = "INSERT OR IGNORE INTO solicitudes (origen, destino, fecha) VALUES (?, ?, ?)";
        try (PreparedStatement ps = conexion.prepareStatement(sql)) {
            ps.setString(1, origen);
            ps.setString(2, destino);
            ps.setLong(3, System.currentTimeMillis());
            return ps.executeUpdate() == 1;
        }
    }

    public synchronized boolean existeSolicitud(String origen, String destino) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "SELECT 1 FROM solicitudes WHERE origen = ? AND destino = ?")) {
            ps.setString(1, origen);
            ps.setString(2, destino);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    // usuarios que le han mandado solicitud a destino, de la mas antigua a la mas nueva
    public synchronized List<String> getSolicitudesPendientes(String destino) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "SELECT origen FROM solicitudes WHERE destino = ? ORDER BY fecha")) {
            ps.setString(1, destino);
            return leerLista(ps);
        }
    }

    // rechaza la solicitud, devuelve false si no existia
    public synchronized boolean eliminarSolicitud(String origen, String destino) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "DELETE FROM solicitudes WHERE origen = ? AND destino = ?")) {
            ps.setString(1, origen);
            ps.setString(2, destino);
            return ps.executeUpdate() == 1;
        }
    }

    // acepta la solicitud: la borra (y la inversa si la habia) y crea la amistad
    // va en una transaccion para que no se quede a medias si falla algo
    // devuelve false si la solicitud no existia, asi nadie puede crear amistades sin que se las hayan pedido
    public synchronized boolean aceptarSolicitud(String origen, String destino) throws SQLException {
        conexion.setAutoCommit(false);
        try {
            if (!eliminarSolicitud(origen, destino)) {
                conexion.rollback();
                return false;
            }
            eliminarSolicitud(destino, origen);
            try (PreparedStatement ps = conexion.prepareStatement(
                    "INSERT OR IGNORE INTO amistades (usuario1, usuario2) VALUES (?, ?)")) {
                ps.setString(1, menor(origen, destino));
                ps.setString(2, mayor(origen, destino));
                ps.executeUpdate();
            }
            conexion.commit();
            return true;
        } catch (SQLException e) {
            conexion.rollback();
            throw e;
        } finally {
            conexion.setAutoCommit(true);
        }
    }

    public synchronized void cerrar() {
        try {
            conexion.close();
        } catch (SQLException ignored) {
            // si ya estaba cerrada no hacemos nada
        }
    }


    private boolean estaVacia() throws SQLException {
        try (Statement st = conexion.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM usuarios")) {
            return rs.getInt(1) == 0;
        }
    }

    // crea los usuarios de prueba con su hash y despues carga sus amistades y solicitudes del script
    private void cargarDatosIniciales() throws SQLException, IOException {
        for (String nombre : USUARIOS_PRUEBA) {
            String sal = Seguridad.generarSal();
            registrarUsuario(nombre, Seguridad.hash(CLAVE_PRUEBA.toCharArray(), sal), sal);
        }
        ejecutarScript("/bd/datos_iniciales.sql");
        System.out.println("BD: creados los usuarios de prueba " + String.join(", ", USUARIOS_PRUEBA)
                + " (clave " + CLAVE_PRUEBA + ")");
    }

    // lee un .sql de resources y ejecuta cada sentencia separada por ;
    private void ejecutarScript(String recurso) throws SQLException, IOException {
        String script;
        try (InputStream in = BaseDatos.class.getResourceAsStream(recurso)) {
            if (in == null) {
                throw new IOException("No se encuentra el recurso " + recurso);
            }
            script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        // quitamos las lineas de comentario para que no molesten al separar
        StringBuilder sinComentarios = new StringBuilder();
        for (String linea : script.split("\n")) {
            if (!linea.trim().startsWith("--")) {
                sinComentarios.append(linea).append('\n');
            }
        }
        try (Statement st = conexion.createStatement()) {
            for (String sentencia : sinComentarios.toString().split(";")) {
                if (!sentencia.isBlank()) {
                    st.execute(sentencia);
                }
            }
        }
    }

    private List<String> leerLista(PreparedStatement ps) throws SQLException {
        List<String> lista = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                lista.add(rs.getString(1));
            }
        }
        return lista;
    }

    // para guardar las amistades siempre ordenadas (usuario1 < usuario2)
    private static String menor(String a, String b) {
        return a.compareTo(b) < 0 ? a : b;
    }

    private static String mayor(String a, String b) {
        return a.compareTo(b) < 0 ? b : a;
    }

    // ---------------- grupos de amistad con nombre (privados) ----------------

    // crea un grupo; devuelve id o -1 si ya existe (propietario,nombre)
    public synchronized long crearGrupo(String propietario, String nombre) throws SQLException {
        String sql = "INSERT OR IGNORE INTO grupos (propietario, nombre, creado) VALUES (?, ?, ?)";
        try (PreparedStatement ps = conexion.prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, propietario);
            ps.setString(2, nombre);
            ps.setLong(3, System.currentTimeMillis());
            if (ps.executeUpdate() != 1) {
                return -1; // ya existe
            }
            try (ResultSet rs = ps.getGeneratedKeys()) {
                return rs.next() ? rs.getLong(1) : -1;
            }
        }
    }

    // borra el grupo (miembros en cascada); solo si es del propietario
    public synchronized boolean eliminarGrupo(String propietario, long grupo) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "DELETE FROM grupos WHERE id = ? AND propietario = ?")) {
            ps.setLong(1, grupo);
            ps.setString(2, propietario);
            return ps.executeUpdate() == 1;
        }
    }

    // true si el grupo existe y pertenece al propietario
    public synchronized boolean esPropietarioGrupo(String propietario, long grupo) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "SELECT 1 FROM grupos WHERE id = ? AND propietario = ?")) {
            ps.setLong(1, grupo);
            ps.setString(2, propietario);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    // grupos propios con miembros, ordenados por nombre
    public synchronized List<com.daniel.compartido.Grupo> getGrupos(String propietario) throws SQLException {
        List<com.daniel.compartido.Grupo> out = new ArrayList<>();
        try (PreparedStatement ps = conexion.prepareStatement(
                "SELECT id, nombre, creado FROM grupos WHERE propietario = ? ORDER BY nombre")) {
            ps.setString(1, propietario);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong(1);
                    out.add(new com.daniel.compartido.Grupo(id, propietario, rs.getString(2), rs.getLong(3),
                            getMiembrosGrupo(id)));
                }
            }
        }
        return out;
    }

    // nombre del grupo por id (o null)
    public synchronized String getNombreGrupo(long grupo) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement("SELECT nombre FROM grupos WHERE id = ?")) {
            ps.setLong(1, grupo);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    // miembros de un grupo, ordenados
    public synchronized List<String> getMiembrosGrupo(long grupo) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "SELECT usuario FROM miembros_grupo WHERE grupo = ? ORDER BY 1")) {
            ps.setLong(1, grupo);
            return leerLista(ps);
        }
    }

    // anade miembro; el usuario debe existir; devuelve false si ya estaba o grupo inexistente
    public synchronized boolean anadirMiembroGrupo(long grupo, String usuario) throws SQLException {
        if (!existeUsuario(usuario)) {
            return false;
        }
        String sql = "INSERT OR IGNORE INTO miembros_grupo (grupo, usuario) VALUES (?, ?)";
        try (PreparedStatement ps = conexion.prepareStatement(sql)) {
            ps.setLong(1, grupo);
            ps.setString(2, usuario);
            return ps.executeUpdate() == 1;
        }
    }

    // quita miembro; devuelve false si no estaba
    public synchronized boolean quitarMiembroGrupo(long grupo, String usuario) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "DELETE FROM miembros_grupo WHERE grupo = ? AND usuario = ?")) {
            ps.setLong(1, grupo);
            ps.setString(2, usuario);
            return ps.executeUpdate() == 1;
        }
    }
}
