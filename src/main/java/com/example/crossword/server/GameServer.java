package com.example.crossword.server;

import com.example.crossword.model.Crossword;

import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.List;

public class GameServer {
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 5000;
        List<Crossword> pool = CrosswordLoader.load(Path.of("data", "crosswords.json"));
        GameRoom room = new GameRoom(pool);
        System.out.println("Servidor iniciado en puerto " + port + ". Esperando dos jugadores...");
        try (ServerSocket server = new ServerSocket(port)) {
            int nextPlayer = 1;
            while (true) {
                Socket socket = server.accept();
                if (nextPlayer > 2) {
                    socket.close();
                    continue;
                }
                PlayerConnection player = new PlayerConnection(socket, nextPlayer++, room);
                if (!room.add(player)) {
                    socket.close();
                    nextPlayer--;
                    continue;
                }
                new Thread(player::run, "player-" + player.getNumber()).start();
            }
        }
    }
}
