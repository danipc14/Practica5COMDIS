package com.daniel.cliente.gui;

import com.daniel.cliente.Cliente;
import com.daniel.compartido.Grupo;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.List;

/**
 * <b>Grupos de amistad con nombre</b> (privados). Crear/eliminar grupo + anadir/quitar miembro.
 * NO crea amistad; usa {@code PanelSolicitudes} para eso. RMI fuera del EDT.
 */
public class PanelGrupos extends JPanel {

    private final Cliente cliente;

    private final JTextField campoNombreGrupo = new JTextField(12);
    private final JButton btnCrear = new JButton("Crear grupo");
    private final DefaultListModel<String> modeloGrupos = new DefaultListModel<>();
    private final JList<String> listaGrupos = new JList<>(modeloGrupos);
    private final JButton btnEliminar = new JButton("Eliminar grupo");
    private final JTextField campoMiembro = new JTextField(10);
    private final JButton btnAnadir = new JButton("Anadir");
    private final JButton btnQuitar = new JButton("Quitar");
    private final JLabel estado = new JLabel(" ");

    // ids paralelos a modeloGrupos
    private final java.util.List<Long> idsGrupos = new java.util.ArrayList<>();

    public PanelGrupos(Cliente cliente) {
        this.cliente = cliente;
        construir();
    }

    private void construir() {
        setLayout(new BorderLayout(4, 4));
        setBorder(BorderFactory.createTitledBorder("Grupos de amistad"));

        JPanel crear = new JPanel();
        crear.setLayout(new BoxLayout(crear, BoxLayout.X_AXIS));
        crear.add(new JLabel("Nuevo grupo:"));
        crear.add(campoNombreGrupo);
        crear.add(btnCrear);
        btnCrear.addActionListener(e -> crearGrupo());

        listaGrupos.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane scroll = new JScrollPane(listaGrupos);
        scroll.setPreferredSize(new Dimension(180, 90));

        JPanel miembros = new JPanel();
        miembros.setLayout(new BoxLayout(miembros, BoxLayout.X_AXIS));
        miembros.add(campoMiembro);
        miembros.add(btnAnadir);
        miembros.add(btnQuitar);
        btnAnadir.addActionListener(e -> anadirMiembro());
        btnQuitar.addActionListener(e -> quitarMiembro());

        JPanel sur = new JPanel();
        sur.setLayout(new BoxLayout(sur, BoxLayout.Y_AXIS));
        JPanel accionesGrupo = new JPanel();
        accionesGrupo.add(btnEliminar);
        accionesGrupo.add(miembros);
        sur.add(accionesGrupo);
        sur.add(estado);
        btnEliminar.addActionListener(e -> eliminarGrupo());

        add(crear, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(sur, BorderLayout.SOUTH);

        refrescar();
    }

    public void refrescar() {
        if (!cliente.haySesion()) {
            return;
        }
        Thread hilo = new Thread(() -> {
            try {
                List<Grupo> grupos = cliente.getGrupos();
                SwingUtilities.invokeLater(() -> {
                    modeloGrupos.clear();
                    idsGrupos.clear();
                    for (Grupo g : grupos) {
                        modeloGrupos.addElement(g.nombre() + " (" + g.miembros().size() + ")");
                        idsGrupos.add(g.id());
                    }
                });
            } catch (Exception ignored) {
            }
        }, "grupos-refrescar");
        hilo.setDaemon(true);
        hilo.start();
    }

    private Long grupoSeleccionado() {
        int i = listaGrupos.getSelectedIndex();
        return (i >= 0 && i < idsGrupos.size()) ? idsGrupos.get(i) : null;
    }

    private void crearGrupo() {
        String nombre = campoNombreGrupo.getText().trim();
        if (nombre.isEmpty()) {
            estado.setText("Nombre de grupo vacio.");
            return;
        }
        async("crear-grupo", () -> {
            try {
                cliente.crearGrupo(nombre);
                SwingUtilities.invokeLater(() -> {
                    campoNombreGrupo.setText("");
                    refrescar();
                });
            } catch (Exception ex) {
                error("No se pudo crear.", ex);
            }
        });
    }

    private void eliminarGrupo() {
        Long g = grupoSeleccionado();
        if (g == null) {
            return;
        }
        async("eliminar-grupo", () -> {
            try {
                cliente.eliminarGrupo(g);
                SwingUtilities.invokeLater(this::refrescar);
            } catch (Exception ex) {
                error("No se pudo eliminar.", ex);
            }
        });
    }

    private void anadirMiembro() {
        Long g = grupoSeleccionado();
        String u = campoMiembro.getText().trim();
        if (g == null || u.isEmpty()) {
            return;
        }
        async("anadir-miembro", () -> {
            try {
                cliente.anadirMiembroGrupo(g, u); // no crea amistad
                SwingUtilities.invokeLater(() -> {
                    campoMiembro.setText("");
                    refrescar();
                });
            } catch (Exception ex) {
                error("No se pudo anadir.", ex);
            }
        });
    }

    private void quitarMiembro() {
        Long g = grupoSeleccionado();
        String u = campoMiembro.getText().trim();
        if (g == null || u.isEmpty()) {
            return;
        }
        async("quitar-miembro", () -> {
            try {
                cliente.quitarMiembroGrupo(g, u);
                SwingUtilities.invokeLater(this::refrescar);
            } catch (Exception ex) {
                error("No se pudo quitar.", ex);
            }
        });
    }

    private void async(String nombre, Runnable r) {
        Thread t = new Thread(r, nombre);
        t.setDaemon(true);
        t.start();
    }

    private void error(String titulo, Exception ex) {
        String m = ex.getMessage();
        SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, (m == null ? ex.toString() : m),
                titulo, JOptionPane.ERROR_MESSAGE));
    }
}
