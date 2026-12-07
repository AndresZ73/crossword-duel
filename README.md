# Crossword Duel game

You need at least 2 players in order to play! (although you can play by your own if you run 2 clients in the terminal)

# Instructions to run the game

## 1. Open a terminal and locate the game folder

## 2. Run the server with the following command:

`mvn compile exec:java -Dexec.mainClass="com.example.crossword.server.GameServer"`

After running this command in the terminal, the server should show you its IP address that each client will have to enter in order to play

## 3. Run the game client with the following command:

`mvn javafx:run`

After running the client click on the `play` button, enter the IP address provided by the server and have fun!
