package com.majorware.neopad;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WifiGamepadService {

    private static final String TAG = "WifiGamepadService";
    private static volatile WifiGamepadService instance;

    public interface PingCallback {
        void onSuccess(long latencyMs);
        void onFailure(String error);
    }

    public interface DiscoveryCallback {
        void onServerFound(String ip, String hostname);
        void onNotFound();
    }

    private final Context context;
    private final PadPreferences prefs;
    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private DatagramSocket socket;
    private InetAddress cachedAddress;
    private String cachedHost = "";
    private int cachedPort = 8888;
    private byte sequenceNumber = 0;

    public static WifiGamepadService getInstance(Context ctx) {
        if (instance == null) {
            synchronized (WifiGamepadService.class) {
                if (instance == null) {
                    instance = new WifiGamepadService(ctx.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private WifiGamepadService(Context context) {
        this.context = context;
        this.prefs = new PadPreferences(context);
        initSocket();
    }

    private void initSocket() {
        networkExecutor.execute(() -> {
            try {
                if (socket == null || socket.isClosed()) {
                    socket = new DatagramSocket();
                    socket.setTrafficClass(0x10); // IPTOS_LOWDELAY pour latence minimale
                }
            } catch (Exception e) {
                Log.e(TAG, "Erreur création socket UDP: " + e.getMessage());
            }
        });
    }

    /**
     * Envoie le rapport de jeu en Wi-Fi UDP (< 1 ms sur réseau local)
     * Format: 9 octets [Magic(2), Seq(1), Buttons(2), LX(1), LY(1), RX(1), RY(1)]
     */
    public void sendReport(int buttonsMask, byte lx, byte ly, byte rx, byte ry) {
        final String host = prefs.getWifiHost();
        final int port = prefs.getWifiPort();
        final byte seq = sequenceNumber++;

        final byte[] buffer = new byte[9];
        buffer[0] = 0x4E; // 'N'
        buffer[1] = 0x50; // 'P'
        buffer[2] = seq;
        buffer[3] = (byte) (buttonsMask & 0xFF);
        buffer[4] = (byte) ((buttonsMask >> 8) & 0xFF);
        buffer[5] = lx;
        buffer[6] = ly;
        buffer[7] = rx;
        buffer[8] = ry;

        networkExecutor.execute(() -> {
            try {
                if (socket == null || socket.isClosed()) {
                    socket = new DatagramSocket();
                    socket.setTrafficClass(0x10);
                }

                if (!host.equals(cachedHost) || cachedAddress == null) {
                    cachedAddress = InetAddress.getByName(host);
                    cachedHost = host;
                    cachedPort = port;
                }

                DatagramPacket packet = new DatagramPacket(buffer, buffer.length, cachedAddress, port);
                socket.send(packet);
            } catch (Exception e) {
                Log.v(TAG, "Erreur envoi UDP: " + e.getMessage());
            }
        });
    }

    /**
     * Teste la réactivité et la latence ping avec le serveur récepteur sur PC
     */
    public void testConnection(String host, int port, PingCallback callback) {
        networkExecutor.execute(() -> {
            try {
                DatagramSocket testSocket = new DatagramSocket();
                testSocket.setSoTimeout(1000); // 1 seconde max

                byte[] pingData = "NEOPAD_PING".getBytes();
                InetAddress address = InetAddress.getByName(host);
                DatagramPacket sendPacket = new DatagramPacket(pingData, pingData.length, address, port);

                long startTime = System.currentTimeMillis();
                testSocket.send(sendPacket);

                byte[] recvBuf = new byte[64];
                DatagramPacket recvPacket = new DatagramPacket(recvBuf, recvBuf.length);
                testSocket.receive(recvPacket);
                long latency = System.currentTimeMillis() - startTime;

                testSocket.close();

                mainHandler.post(() -> {
                    if (callback != null) callback.onSuccess(latency);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (callback != null) callback.onFailure(e.getMessage() != null ? e.getMessage() : "Délai d'attente dépassé");
                });
            }
        });
    }

    /**
     * Recherche automatique du PC sur le réseau local via broadcast UDP
     */
    public void discoverServer(DiscoveryCallback callback) {
        networkExecutor.execute(() -> {
            try {
                DatagramSocket discSocket = new DatagramSocket();
                discSocket.setBroadcast(true);
                discSocket.setSoTimeout(1500); // 1.5s max

                byte[] discData = "NEOPAD_DISCOVER".getBytes();
                DatagramPacket discPacket = new DatagramPacket(
                        discData,
                        discData.length,
                        InetAddress.getByName("255.255.255.255"),
                        8888
                );
                discSocket.send(discPacket);

                byte[] recvBuf = new byte[128];
                DatagramPacket recvPacket = new DatagramPacket(recvBuf, recvBuf.length);
                discSocket.receive(recvPacket);

                String msg = new String(recvPacket.getData(), 0, recvPacket.getLength());
                String foundIp = recvPacket.getAddress().getHostAddress();
                String hostname = "PC";
                if (msg.startsWith("NEOPAD_SERVER_HERE:")) {
                    hostname = msg.substring("NEOPAD_SERVER_HERE:".length());
                }

                final String finalHostname = hostname;
                final String finalIp = foundIp;
                discSocket.close();

                mainHandler.post(() -> {
                    if (callback != null) callback.onServerFound(finalIp, finalHostname);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (callback != null) callback.onNotFound();
                });
            }
        });
    }
}
