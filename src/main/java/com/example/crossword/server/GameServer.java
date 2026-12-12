package com.example.crossword.server;

import com.example.crossword.model.Crossword;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.List;

public class GameServer {
    // Loads the puzzle pool, prints connection details, then accepts clients concurrently.
    public static void main(String[] args) throws IOException {
        // Keep the client and server on the same fixed port.
        int port = 5000;
        List<Crossword> pool = CrosswordLoader.loadAll(Path.of("data", "crosswords"));
        GameRoom room = new GameRoom(pool);
        String ip = InetAddress.getLocalHost().getHostAddress();
        System.out.println("Server IP: " + ip);
        System.out.println("Server port: " + port);
        System.out.println("Waiting for two players...");
        try (ServerSocket server = new ServerSocket(port)) {
            while (true) {
                Socket socket = server.accept();
                PlayerConnection player = new PlayerConnection(socket, room);
                // A client that has not sent JOIN must not block new connections.
                new Thread(player::run).start();
            }
        }
    }
}
