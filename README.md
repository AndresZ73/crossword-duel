# Crossword Duel

Crossword Duel is a two-player crossword game. The server manages the room and game, and each JavaFX client displays one player's puzzle and score.

## Requirements

- Java 17 or later
- Maven
- The project files in this repository, including `data/crosswords`

## Run the game

1. Open a terminal in the project folder.
2. Start the server:

   `mvn compile exec:java "-Dexec.mainClass=com.example.crossword.server.GameServer"`

   The server prints its IP address and listens on port `5000`.
3. Start two clients, each in a separate terminal:

   `mvn javafx:run`

4. In each client, select **Play**, enter the server's IP address, and choose a username. Both players must select **Ready** to begin.

Players on another computer must use the server computer's reachable IP address and be able to connect to port `5000`. To stop a client or the server, press `Ctrl+C` in its terminal or close its window.
