package com.daniel.servidor;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Pattern;

// utilidades de seguridad del servidor: comprobar claves, tokens y validacion de datos
// todo es static y sin estado (salvo el SecureRandom, que es thread safe) asi que se puede usar desde varios hilos rmi
public final class Seguridad {

    // nombres de 3 a 20 caracteres, solo minusculas, numeros y _ (normalizamos antes a minusculas)
    private static final Pattern PATRON_NOMBRE = Pattern.compile("^[a-z0-9_]{3,20}$");

    public static final int CLAVE_MIN = 6;
    public static final int CLAVE_MAX = 64;

    private static final int BYTES_TOKEN = 32;

    // generador criptografico, Random normal es predecible y no vale para tokens
    private static final SecureRandom RANDOM = new SecureRandom();

    private Seguridad() {
    }

    // pasa el nombre a minusculas y sin espacios, devuelve null si no es valido
    // asi "Ana" y "ana" son el mismo usuario y nadie puede crear uno que se confunda con otro
    public static String normalizarNombre(String nombre) {
        if (nombre == null) {
            return null;
        }
        String normalizado = nombre.trim().toLowerCase(Locale.ROOT);
        return PATRON_NOMBRE.matcher(normalizado).matches() ? normalizado : null;
    }

    public static boolean esClaveValida(char[] clave) {
        return clave != null && clave.length >= CLAVE_MIN && clave.length <= CLAVE_MAX;
    }

    // compara la clave escrita con la guardada en la bd, en tiempo constante para no dar pistas por el tiempo de respuesta
    public static boolean comprobarClave(char[] clave, String claveGuardada) {
        return clave != null && iguales(new String(clave), claveGuardada);
    }

    // token de sesion o clave de canal: 32 bytes aleatorios en base64, imposible de adivinar
    public static String generarToken() {
        byte[] token = new byte[BYTES_TOKEN];
        RANDOM.nextBytes(token);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(token);
    }

    // comparacion de strings en tiempo constante (equals para en el primer caracter distinto)
    public static boolean iguales(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(a.getBytes(), b.getBytes());
    }

    // sobreescribe la clave en memoria cuando ya no la necesitamos
    public static void borrar(char[] clave) {
        if (clave != null) {
            Arrays.fill(clave, '\0');
        }
    }
}
