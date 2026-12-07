package com.example.crossword.server;

import com.example.crossword.model.Crossword;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.List;

public class GameServer {
    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 5000;
        List<Crossword> pool = CrosswordLoader.loadAll(Path.of("data", "crosswords"));
        GameRoom room = new GameRoom(pool);
        String ip = InetAddress.getLocalHost().getHostAddress();
        System.out.println("Server IP: " + ip);
        System.out.println("Server port: " + port);
        System.out.println("Waiting for two players...");
        try (ServerSocket server = new ServerSocket(port)) {
            int nextPlayer = 1;
            while (true) {
                Socket socket = server.accept();
                if (nextPlayer > 2) {
                    socket.close();
                    continue;
                }
                PlayerConnection player = new PlayerConnection(socket, nextPlayer++, room);
                new Thread(player::run, "player-" + player.getNumber()).start();
            }
        }
    }
}
