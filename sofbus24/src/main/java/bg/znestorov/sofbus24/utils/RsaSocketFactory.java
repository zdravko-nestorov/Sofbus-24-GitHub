package bg.znestorov.sofbus24.utils;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Secure connections without ECDSA, so the server sends its RSA certificate. Android 7.0 refuses
 * an ECDSA certificate with the curve P-384. The checks of the certificate are those of Android
 */
class RsaSocketFactory extends SSLSocketFactory {

    private final SSLSocketFactory factory;

    RsaSocketFactory(SSLSocketFactory factory) {
        this.factory = factory;
    }

    private static String[] withoutEcdsa(String[] ciphers) {
        List<String> others = new ArrayList<>();
        for (String cipher : ciphers) {
            if (!cipher.contains("ECDSA")) {
                others.add(cipher);
            }
        }
        return others.toArray(new String[0]);
    }

    private static Socket withoutEcdsa(Socket socket) {
        SSLSocket sslSocket = (SSLSocket) socket;
        sslSocket.setEnabledCipherSuites(withoutEcdsa(sslSocket.getEnabledCipherSuites()));
        return sslSocket;
    }

    @Override
    public String[] getDefaultCipherSuites() {
        return withoutEcdsa(factory.getDefaultCipherSuites());
    }

    @Override
    public String[] getSupportedCipherSuites() {
        return withoutEcdsa(factory.getSupportedCipherSuites());
    }

    @Override
    public Socket createSocket() throws IOException {
        return withoutEcdsa(factory.createSocket());
    }

    @Override
    public Socket createSocket(Socket socket, String host, int port, boolean autoClose) throws IOException {
        return withoutEcdsa(factory.createSocket(socket, host, port, autoClose));
    }

    @Override
    public Socket createSocket(String host, int port) throws IOException {
        return withoutEcdsa(factory.createSocket(host, port));
    }

    @Override
    public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
        return withoutEcdsa(factory.createSocket(host, port, localHost, localPort));
    }

    @Override
    public Socket createSocket(InetAddress host, int port) throws IOException {
        return withoutEcdsa(factory.createSocket(host, port));
    }

    @Override
    public Socket createSocket(InetAddress host, int port, InetAddress localHost, int localPort) throws IOException {
        return withoutEcdsa(factory.createSocket(host, port, localHost, localPort));
    }
}
