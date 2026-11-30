package com.daniel.cliente.gui;

import com.daniel.cliente.Cliente;
import com.daniel.compartido.ExcepcionChat;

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
import java.rmi.RemoteException;

// ventana de inicio de sesion, es lo primero que ve el usuario
// si el login va bien se cierra y abre la ventana principal del chat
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

    // monta el formulario y los botones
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

        // se entra con el boton o pulsando enter en la clave
        botonEntrar.addActionListener(e -> iniciarSesion());
        campoClave.addActionListener(e -> iniciarSesion());
        botonRegistro.addActionListener(e -> new VentanaRegistro(cliente, this));

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                // si se cierra sin haber iniciado sesion no queda nada abierto, terminamos el programa
                if (!cliente.haySesion()) {
                    System.exit(0);
                }
            }
        });

        setVisible(true);
    }

    private void iniciarSesion() {
        String usuario = campoUsuario.getText().trim();
        // getPassword devuelve char[] para poder borrar la clave despues, con un String no se puede
        char[] clave = campoClave.getPassword();
        campoClave.setText("");
        if (usuario.isEmpty() || clave.length == 0) {
            estado.setText("Usuario y clave obligatorios.");
            Cliente.borrar(clave);
            return;
        }
        botonEntrar.setEnabled(false);
        estado.setText("Conectando...");

        // la llamada rmi va en otro hilo para que la ventana no se congele mientras espera al servidor
        Thread hilo = new Thread(() -> {
            try {
                cliente.login(usuario, clave); // borra la clave al terminar
                // volvemos al hilo de swing para tocar la interfaz
                SwingUtilities.invokeLater(() -> {
                    dispose();
                    cliente.abrirVentanaPrincipal();
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    estado.setText("No se pudo iniciar sesion.");
                    botonEntrar.setEnabled(true);
                    JOptionPane.showMessageDialog(this, mensajeError(ex), "Login", JOptionPane.ERROR_MESSAGE);
                });
            }
        }, "login");
        hilo.setDaemon(true);
        hilo.start();
    }

    // texto para el usuario: el mensaje del servidor si lo rechaza, o uno generico si falla la red
    // asi no se le muestran excepciones de java ni detalles internos
    static String mensajeError(Exception ex) {
        if (ex instanceof ExcepcionChat) {
            return ex.getMessage();
        }
        if (ex instanceof RemoteException) {
            return "No se puede conectar con el servidor. Comprueba que esta arrancado.";
        }
        return "Error inesperado, intentalo de nuevo.";
    }
}
