package com.example.crossword.client;

import com.example.crossword.common.Message;
import com.google.gson.Gson;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.Optional;

// Keeping one connection lets the same player return to the lobby after each match.
public class CrosswordClient extends Application {
    private static final int SERVER_PORT = 5000;

    private final Gson gson = new Gson();
    private BorderPane root;
    private PrintWriter out;
    private volatile Socket connection;
    private volatile boolean closing;
    private int playerNumber;

    private Label lobbyStatus;
    private Label[] playerNames;
    private Label[] playerReadyLabels;
    private Button readyButton;
    private Message lobbyMessage;
    private String lobbyNotice;

    private GameView gameView;

    @Override
    public void start(Stage stage) {
        root = new BorderPane();
        root.getStyleClass().add("app-root");
        showMainMenu();

        Scene scene = new Scene(root, 1000, 700);
        scene.getStylesheets().add(getClass().getResource("/style.css").toExternalForm());
        stage.setTitle("Crossword Duel");
        stage.setScene(scene);
        stage.setOnCloseRequest(event -> closeConnection());
        stage.show();
    }

    private void closeConnection() {
        closing = true;
        if (connection != null) {
            try {
                connection.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void showMainMenu() {
        root.setTop(null);
        root.setRight(null);
        root.setBottom(null);
        Label title = new Label("CROSSWORD DUEL");
        title.getStyleClass().add("game-title");
        Label subtitle = new Label("Challenge another player");
        subtitle.getStyleClass().add("subtitle");
        Button playButton = new Button("Play");
        playButton.getStyleClass().add("primary-button");
        playButton.setOnAction(event -> askForConnection());

        VBox menu = new VBox(18, title, subtitle, playButton);
        menu.getStyleClass().add("screen");
        menu.setAlignment(Pos.CENTER);
        root.setCenter(menu);
    }

    private void showConnectionError(String text) {
        showMainMenu();
        Alert alert = new Alert(Alert.AlertType.ERROR, text);
        alert.setHeaderText(null);
        styleDialog(alert);
        alert.showAndWait();
    }

    // Collects the server IP and name, checks the name, then begins connecting.
    private void askForConnection() {
        TextInputDialog ipDialog = new TextInputDialog("127.0.0.1");
        ipDialog.setTitle("Connect to a server");
        ipDialog.setHeaderText("Enter the server IP address");
        ipDialog.setContentText("Server IP:");
        styleDialog(ipDialog);
        Optional<String> ip = ipDialog.showAndWait();
        if (ip.isEmpty() || ip.get().trim().isEmpty()) return;

        TextInputDialog nameDialog = new TextInputDialog();
        nameDialog.setTitle("Choose a username");
        nameDialog.setHeaderText("Enter the name shown in the game");
        nameDialog.setContentText("Username:");
        styleDialog(nameDialog);
        Optional<String> name = nameDialog.showAndWait();
        if (name.isEmpty() || name.get().trim().isEmpty()) return;

        String username = name.get().trim();
        if (username.length() > 20) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("Username too long");
            alert.setHeaderText(null);
            alert.setContentText("Use a username with no more than 20 characters.");
            styleDialog(alert);
            alert.showAndWait();
            return;
        }

        connect(ip.get().trim(), username);
    }

    private void showLobby() {
        Label title = new Label("Game Lobby");
        title.getStyleClass().add("screen-title");
        lobbyStatus = new Label("Connecting to server...");
        lobbyStatus.getStyleClass().add("status-label");

        playerNames = new Label[2];
        playerReadyLabels = new Label[2];
        VBox firstPlayer = createPlayerCard(0);
        VBox secondPlayer = createPlayerCard(1);
        HBox playerCards = new HBox(24, firstPlayer, secondPlayer);
        playerCards.setAlignment(Pos.CENTER);

        readyButton = new Button("Ready");
        readyButton.getStyleClass().add("primary-button");
        readyButton.setDisable(true);
        readyButton.setOnAction(event -> {
            send(new Message("READY"));
            readyButton.setDisable(true);
        });

        VBox lobby = new VBox(24, title, lobbyStatus, playerCards, readyButton);
        lobby.getStyleClass().add("screen");
        lobby.setAlignment(Pos.CENTER);
        root.setCenter(lobby);
    }

    private VBox createPlayerCard(int index) {
        Label number = new Label("PLAYER " + (index + 1));
        number.getStyleClass().add("player-number");
        playerNames[index] = new Label("Waiting for player...");
        playerNames[index].getStyleClass().add("player-name");
        playerReadyLabels[index] = new Label("Not connected");
        playerReadyLabels[index].getStyleClass().add("player-status");

        VBox card = new VBox(16, number, playerNames[index], playerReadyLabels[index]);
        card.getStyleClass().add("player-card");
        card.setAlignment(Pos.CENTER);
        return card;
    }

    private void styleDialog(Dialog<?> dialog) {
        dialog.getDialogPane().getStylesheets().add(getClass().getResource("/style.css").toExternalForm());
    }

    // Maps the server's two player slots to the lobby and enables Ready only when allowed.
    private void updateLobby(Message message) {
        lobbyMessage = message;

        int connectedPlayers = 0;
        for (int i = 0; i < 2; i++) {
            String name = message.names[i];
            if (name == null || name.isEmpty()) {
                playerNames[i].setText("Waiting for player...");
                playerReadyLabels[i].setText("Not connected");
            } else {
                connectedPlayers++;
                if (i + 1 == playerNumber) name += " (You)";
                playerNames[i].setText(name);
                playerReadyLabels[i].setText(message.readyStatus[i] ? "Ready" : "Not ready");
            }
        }

        if (lobbyNotice != null && connectedPlayers == 2) {
            lobbyStatus.setText(lobbyNotice + " Ready for another game.");
        } else if (connectedPlayers < 2) {
            lobbyStatus.setText("Waiting for the other player to connect...");
        } else if (message.readyStatus[0] && message.readyStatus[1]) {
            lobbyStatus.setText("Both players are ready. Starting the game...");
        } else {
            lobbyStatus.setText("Both players are connected. Get ready to play.");
        }

        boolean canGetReady = connectedPlayers == 2 && playerNumber > 0
                && !message.readyStatus[playerNumber - 1];
        readyButton.setDisable(!canGetReady);
    }

    // Connects in the background, sends JOIN, then forwards incoming messages to the UI.
    private void connect(String host, String username) {
        // Socket connection attempts can block, so keep them off the JavaFX thread.
        new Thread(() -> {
            try (Socket socket = new Socket(host, SERVER_PORT)) {
                connection = socket;
                if (closing) return;
                try (PrintWriter writer = new PrintWriter(socket.getOutputStream(), true);
                     BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {
                    out = writer;
                    Message join = new Message("JOIN");
                    join.name = username;
                    send(join);

                    boolean receivedReply = false;
                    String line;
                    // Server messages arrive on this thread; UI updates run on JavaFX.
                    while ((line = in.readLine()) != null) {
                        Message message = gson.fromJson(line, Message.class);
                        if (message.type.equals("WELCOME") || message.type.equals("ERROR")) receivedReply = true;
                        Platform.runLater(() -> handle(message));
                    }
                    if (!receivedReply && !closing) {
                        Platform.runLater(() -> showConnectionError("The server closed the connection."));
                    }
                }
            } catch (Exception e) {
                if (!closing) {
                    Platform.runLater(() -> {
                        if (playerNumber == 0) showConnectionError("Could not connect. Check the IP and try again.");
                        else if (gameView != null) gameView.setStatus("Connection to the server was lost.");
                        else lobbyStatus.setText("Connection to the server was lost.");
                    });
                }
            }
        }, "server-reader").start();
    }

    // Lobby messages refresh the lobby, ROUND opens the board, and END returns to the lobby.
    private void handle(Message message) {
        if (message.type.equals("WELCOME")) {
            playerNumber = message.player;
            if (playerNames == null) showLobby();
            if (lobbyMessage != null) updateLobby(lobbyMessage);
        } else if (message.type.equals("LOBBY")) {
            // The server may send LOBBY before WELCOME assigns this client's player number.
            if (playerNames == null) lobbyMessage = message;
            else updateLobby(message);
        } else if (message.type.equals("ROUND")) {
            showGame(message);
        } else if (message.type.equals("ERROR")) {
            if (playerNumber == 0) showConnectionError(message.text);
            else lobbyStatus.setText(message.text);
        } else if (message.type.equals("END")) {
            // Keep the result because the following LOBBY update changes the status label.
            lobbyNotice = message.text;
            gameView = null;
            showLobby();
            lobbyStatus.setText(lobbyNotice);
        } else if (gameView != null) {
            gameView.handle(message);
        } else if (message.type.equals("STATUS") && lobbyStatus != null) {
            lobbyStatus.setText(message.text);
        }
    }

    private void showGame(Message message) {
        gameView = new GameView(message.crossword, message.text, this::send);
        root.setCenter(gameView);
    }

    private void send(Message message) {
        if (out != null) out.println(gson.toJson(message));
    }

    public static void main(String[] args) {
        launch(args);
    }
}
