package com.daniel.cliente.gui;

import com.daniel.cliente.Cliente;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * <b>Persona A.</b> Login + boton de registro.
 *
 * <p>Al validar llama {@code cliente.login(usuario, clave)} (RMI FUERA del EDT) y, si todo
 * va bien, {@code cliente.abrirVentanaPrincipal()}. La clave ({@code char[]}) la limpia
 * {@link Cliente#login}; aqui se borra tambien el campo.</p>
 */
public class VentanaLogin extends JFrame {

    private final Cliente cliente;

    private final JTextField campoUsuario = new JTextField(16);
    private final JPasswordField campoClave = new JPasswordField(16);
    private final JLabel estado = new JLabel(" ");
    private final JButton botonEntrar = new JButton("Iniciar sesion");
    private final JButton botonRegistro = new JButton("Registrarse...");

    public VentanaLogin(Cliente cliente) {
        super("Acceso al chat");
        this.cliente = cliente;
        construir();
    }

    private void construir() {
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(360, 200);
        setLocationRelativeTo(null);

        JPanel formulario = new JPanel(new GridLayout(2, 2, 4, 4));
        formulario.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        formulario.add(new JLabel("Usuario:"));
        formulario.add(campoUsuario);
        formulario.add(new JLabel("Clave:"));
        formulario.add(campoClave);

        JPanel botones = new JPanel();
        botones.add(botonEntrar);
        botones.add(botonRegistro);

        JPanel sur = new JPanel(new BorderLayout());
        sur.add(botones, BorderLayout.NORTH);
        sur.add(estado, BorderLayout.SOUTH);

        add(formulario, BorderLayout.CENTER);
        add(sur, BorderLayout.SOUTH);

        botonEntrar.addActionListener(e -> iniciarSesion());
        campoClave.addActionListener(e -> iniciarSesion());
        botonRegistro.addActionListener(e -> abrirRegistro());

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                // si nunca se inicio sesion, no hay nada que cerrar; salimos
                if (!cliente.haySesion()) {
                    System.exit(0);
                }
            }
        });

        setVisible(true);
    }

    private void iniciarSesion() {
        String usuario = campoUsuario.getText().trim();
        char[] clave = campoClave.getPassword();
        if (usuario.isEmpty() || clave.length == 0) {
            estado.setText("Usuario y clave obligatorios.");
            Cliente.borrar(clave);
            return;
        }
        botonEntrar.setEnabled(false);
        estado.setText("Conectando...");

        Thread hilo = new Thread(() -> {
            try {
                cliente.login(usuario, clave); // limpia 'clave' en finally
                SwingUtilities.invokeLater(() -> {
                    campoClave.setText("");
                    estado.setText(" ");
                    dispose();                 // cerrar login
                    cliente.abrirVentanaPrincipal(); // abrir ventana principal (B)
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    estado.setText("No se pudo iniciar sesion.");
                    botonEntrar.setEnabled(true);
                    JOptionPane.showMessageDialog(this, mensaje(ex), "Login", JOptionPane.ERROR_MESSAGE);
                });
            } finally {
                campoClave.setText("");
            }
        }, "login");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void abrirRegistro() {
        new VentanaRegistro(cliente, this);
    }

    private static String mensaje(Exception ex) {
        String m = ex.getMessage();
        return (m == null || m.isBlank()) ? ex.toString() : m;
    }
}
