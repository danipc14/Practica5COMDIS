package com.daniel.compartido;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * Grupo de amistad con nombre, <b>privado</b> del propietario.
 * Organiza miembros; <b>no crea ni sustituye amistad</b> ({@code amistades} sigue aparte).
 */
public record Grupo(
        long id,
        String propietario,
        String nombre,
        long creado,
        List<String> miembros
) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public Grupo {
        miembros = miembros == null ? List.of() : List.copyOf(miembros);
    }
}
