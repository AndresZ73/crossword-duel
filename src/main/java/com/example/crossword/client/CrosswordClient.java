package com.example.crossword.client;

import com.example.crossword.common.Message;
import com.example.crossword.model.Crossword;
import com.example.crossword.model.WordEntry;
import com.google.gson.Gson;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;

public class CrosswordClient extends Application {
    private static final String SERVER_HOST = "localhost";
    private static final int SERVER_PORT = 5000;

    private final Gson gson = new Gson();
    private final Map<String, Label> cells = new HashMap<>();
    private final Map<Integer, TextField> answerFields = new HashMap<>();
    private PrintWriter out;
    private Label status;
    private Label timer;
    private Label scores;
    private Label title;
    private Button readyButton;
    private VBox clues;
    private Crossword currentCrossword;

    @Override
    public void start(Stage stage) {
        status = new Label("Conectando al servidor...");
        timer = new Label("Tiempo: --:--");
        scores = new Label("Puntos: 0 - 0");
        title = new Label("Crossword Duel");
        readyButton = new Button("Listo");
        readyButton.setDisable(true);
        readyButton.setOnAction(event -> send(Message.of("READY")));

        HBox top = new HBox(18, status, readyButton, timer, scores);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(12));
        clues = new VBox(8);
        clues.setPadding(new Insets(10));
        ScrollPane clueScroll = new ScrollPane(clues);
        clueScroll.setFitToWidth(true);
        BorderPane root = new BorderPane();
        root.setTop(top);
        root.setCenter(new Label("Esperando el crossword..."));
        root.setRight(clueScroll);
        root.setBottom(title);
        BorderPane.setMargin(title, new Insets(10));

        Scene scene = new Scene(root, 900, 650);
        stage.setTitle("Crossword Duel");
        stage.setScene(scene);
        stage.show();
        connect(root);
    }

    private void connect(BorderPane root) {
        new Thread(() -> {
            try {
                Socket socket = new Socket(SERVER_HOST, SERVER_PORT);
                out = new PrintWriter(socket.getOutputStream(), true);
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                Platform.runLater(() -> status.setText("Conectado. Esperando al otro jugador."));
                String line;
                while ((line = in.readLine()) != null) {
                    Message message = gson.fromJson(line, Message.class);
                    Platform.runLater(() -> handle(message, root));
                }
            } catch (Exception e) {
                Platform.runLater(() -> status.setText("No se pudo conectar. ¿Está iniciado el servidor?"));
            }
        }, "server-reader").start();
    }

    private void handle(Message message, BorderPane root) {
        if (message.type.equals("WELCOME")) readyButton.setDisable(false);
        if (message.type.equals("STATUS")) status.setText(message.text);
        if (message.type.equals("TIMER")) timer.setText(String.format("Tiempo: %02d:%02d", message.seconds / 60, message.seconds % 60));
        if (message.type.equals("SCORES") && message.scores != null) scores.setText("Puntos: " + message.scores[0] + " - " + message.scores[1]);
        if (message.type.equals("ROUND")) showCrossword(message, root);
        if (message.type.equals("RESULT")) {
            status.setText(message.text);
            if (message.wordIndex >= 0 && answerFields.containsKey(message.wordIndex)) {
                answerFields.get(message.wordIndex).setDisable(true);
                revealWord(message.wordIndex);
            }
        }
        if (message.type.equals("END")) {
            status.setText(message.text);
            readyButton.setDisable(true);
        }
    }

    private void showCrossword(Message message, BorderPane root) {
        Crossword crossword = message.crossword;
        currentCrossword = crossword;
        title.setText(message.text + ": " + crossword.title);
        cells.clear();
        answerFields.clear();
        clues.getChildren().clear();

        GridPane grid = new GridPane();
        grid.setAlignment(Pos.CENTER);
        grid.setPadding(new Insets(15));
        grid.setHgap(1);
        grid.setVgap(1);
        boolean[][] active = new boolean[crossword.rows][crossword.cols];
        for (WordEntry word : crossword.words) {
            boolean down = word.direction.equals("DOWN");
            for (int i = 0; i < word.answer.length(); i++) {
                int row = word.row + (down ? i : 0);
                int col = word.col + (down ? 0 : i);
                active[row][col] = true;
            }
        }
        for (int row = 0; row < crossword.rows; row++) {
            for (int col = 0; col < crossword.cols; col++) {
                String key = key(row, col);
                Rectangle background = new Rectangle(32, 32);
                background.setFill(active[row][col] ? Color.WHITE : Color.DIMGRAY);
                background.setStroke(Color.BLACK);
                Label letter = new Label("");
                letter.setMinSize(32, 32);
                letter.setAlignment(Pos.CENTER);
                letter.setStyle("-fx-font-weight: bold; -fx-font-size: 16px;");
                if (active[row][col]) {
                    StackCell cell = new StackCell(background, letter);
                    grid.add(cell, col, row);
                    cells.put(key, letter);
                } else {
                    grid.add(background, col, row);
                }
            }
        }
        for (int i = 0; i < crossword.words.size(); i++) {
            final int index = i;
            WordEntry word = crossword.words.get(i);
            TextField answer = new TextField();
            answer.setPromptText("Respuesta");
            answer.setPrefColumnCount(10);
            Button submit = new Button("Enviar");
            submit.setOnAction(event -> submit(index, answer.getText()));
            HBox row = new HBox(6, new Label(word.direction + " — " + word.clue), answer, submit);
            row.setAlignment(Pos.CENTER_LEFT);
            clues.getChildren().add(row);
            answerFields.put(index, answer);
        }
        ScrollPane puzzleScroll = new ScrollPane(grid);
        puzzleScroll.setPannable(true);
        root.setCenter(puzzleScroll);
    }

    private void submit(int index, String answer) {
        Message message = Message.of("ANSWER");
        message.wordIndex = index;
        message.answer = answer;
        send(message);
    }

    private void revealWord(int index) {
        if (currentCrossword == null) return;
        WordEntry word = currentCrossword.words.get(index);
        boolean down = word.direction.equals("DOWN");
        for (int i = 0; i < word.answer.length(); i++) {
            int row = word.row + (down ? i : 0);
            int col = word.col + (down ? 0 : i);
            Label cell = cells.get(key(row, col));
            if (cell != null) cell.setText(String.valueOf(word.answer.charAt(i)));
        }
    }

    private String key(int row, int col) { return row + ":" + col; }

    private void send(Message message) {
        if (out != null) out.println(gson.toJson(message));
    }

    private static class StackCell extends javafx.scene.layout.StackPane {
        StackCell(Rectangle background, Label letter) { getChildren().addAll(background, letter); }
    }

    public static void main(String[] args) { launch(args); }
}
