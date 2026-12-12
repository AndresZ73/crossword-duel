package com.example.crossword.client;

import com.example.crossword.common.Message;
import com.example.crossword.model.Crossword;
import com.example.crossword.model.WordEntry;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

import java.util.function.Consumer;

public class GameView extends BorderPane {
    private final Crossword crossword;
    private final Consumer<Message> send;
    private final Label status = new Label("");
    private final Label timer = new Label("Time: 03:00");
    private final Label scores = new Label("Score: 0");
    private final Button skipButton = new Button("Skip crossword");
    private final TextField[][] cells;
    private final boolean[][] locked;
    private final int[][] cellNumbers;
    private final int[] wordNumbers;
    private int selectedWord = -1;
    private int cursorPosition = -1;
    private int lastRow = -1;
    private int lastCol = -1;
    private boolean gameEnded;

    public GameView(Crossword crossword, String roundTitle, Consumer<Message> send) {
        this.crossword = crossword;
        this.send = send;
        cells = new TextField[crossword.rows][crossword.cols];
        locked = new boolean[crossword.rows][crossword.cols];
        cellNumbers = new int[crossword.rows][crossword.cols];
        wordNumbers = new int[crossword.words.size()];
        numberWords();

        skipButton.setOnAction(event -> {
            Message message = new Message("SKIP");
            send.accept(message);
            // Ignore extra clicks while the server is advancing this player.
            skipButton.setDisable(true);
        });
        skipButton.getStyleClass().add("secondary-button");
        HBox top = new HBox(20, status, timer, scores, skipButton);
        top.getStyleClass().add("game-header");
        top.setAlignment(Pos.CENTER_LEFT);
        status.getStyleClass().add("status-label");
        timer.getStyleClass().add("game-metric");
        scores.getStyleClass().add("game-metric");
        setTop(top);
        Label title = new Label(roundTitle + ": " + crossword.title);
        title.getStyleClass().add("round-title");
        setBottom(title);
        ScrollPane grid = new ScrollPane(createGrid());
        grid.setPannable(true);
        setCenter(grid);
        ScrollPane clues = new ScrollPane(createClues());
        clues.setFitToWidth(true);
        setRight(clues);
    }

    // Updates labels from server events and locks cells only after a correct RESULT.
    public void handle(Message message) {
        if (message.type.equals("STATUS")) {
            status.setText(message.text);
        } else if (message.type.equals("TIMER")) {
            timer.setText(String.format("Time: %02d:%02d", message.seconds / 60, message.seconds % 60));
        } else if (message.type.equals("SCORES")) {
            scores.setText(message.names[0] + ": " + message.scores[0]
                    + "  |  " + message.names[1] + ": " + message.scores[1]);
        } else if (message.type.equals("RESULT")) {
            status.setText(message.text);
            if (message.wordIndex >= 0 && message.wordIndex < crossword.words.size()) {
                lockWord(message.wordIndex);
            }
        } else if (message.type.equals("WAIT")) {
            gameEnded = true;
            skipButton.setDisable(true);
            status.setText(message.text);
        }
    }

    public void setStatus(String text) {
        status.setText(text);
    }

    private void numberWords() {
        // Across and down clues that start in one cell share its number.
        int nextNumber = 1;
        for (int row = 0; row < crossword.rows; row++) {
            for (int col = 0; col < crossword.cols; col++) {
                for (int i = 0; i < crossword.words.size(); i++) {
                    WordEntry word = crossword.words.get(i);
                    if (word.row == row && word.col == col) {
                        if (cellNumbers[row][col] == 0) cellNumbers[row][col] = nextNumber++;
                        wordNumbers[i] = cellNumbers[row][col];
                    }
                }
            }
        }
    }

    // Marks cells used by words, then builds letter inputs or blocked squares for each position.
    // Keyboard filters are attached here because the fields are read-only to protect solved crossings.
    private GridPane createGrid() {
        boolean[][] active = new boolean[crossword.rows][crossword.cols];
        for (WordEntry word : crossword.words) {
            boolean down = word.direction.equals("DOWN");
            for (int i = 0; i < word.answer.length(); i++) {
                int row = word.row + (down ? i : 0);
                int col = word.col + (down ? 0 : i);
                active[row][col] = true;
            }
        }

        GridPane grid = new GridPane();
        grid.getStyleClass().add("crossword-grid");
        grid.setAlignment(Pos.CENTER);
        grid.setHgap(1);
        grid.setVgap(1);
        for (int row = 0; row < crossword.rows; row++) {
            for (int col = 0; col < crossword.cols; col++) {
                Rectangle square = new Rectangle(32, 32);
                if (active[row][col]) {
                    square.getStyleClass().add("active-square");
                    TextField cell = new TextField();
                    cell.getStyleClass().add("crossword-cell");
                    cell.setEditable(false);
                    cell.setFocusTraversable(true);
                    cell.setAlignment(Pos.CENTER);
                    cell.setPrefSize(32, 32);
                    cell.setMinSize(32, 32);
                    cell.setMaxSize(32, 32);
                    cell.addEventFilter(KeyEvent.KEY_TYPED, event -> {
                        typeLetter(event.getCharacter());
                        event.consume();
                    });
                    cell.addEventFilter(KeyEvent.KEY_PRESSED, event -> handleKey(event));
                    int cellRow = row;
                    int cellCol = col;
                    cell.setOnMouseClicked(event -> selectCell(cellRow, cellCol));

                    Label number = new Label(cellNumbers[row][col] == 0 ? "" : String.valueOf(cellNumbers[row][col]));
                    number.getStyleClass().add("cell-number");
                    number.setMouseTransparent(true);
                    StackPane pane = new StackPane(square, cell, number);
                    StackPane.setAlignment(number, Pos.TOP_LEFT);
                    cells[row][col] = cell;
                    grid.add(pane, col, row);
                } else {
                    square.getStyleClass().add("blocked-square");
                    grid.add(square, col, row);
                }
            }
        }
        return grid;
    }

    private VBox createClues() {
        VBox clues = new VBox(8);
        VBox across = new VBox(8);
        VBox down = new VBox(8);
        clues.getStyleClass().add("clue-list");
        for (int i = 0; i < crossword.words.size(); i++) {
            WordEntry word = crossword.words.get(i);
            Label clue = new Label(wordNumbers[i] + ". " + word.clue);
            clue.getStyleClass().add("clue-label");
            if (word.direction.equals("ACROSS")) across.getChildren().add(clue);
            else down.getChildren().add(clue);
        }
        Label acrossTitle = new Label("Horizontal");
        Label downTitle = new Label("Vertical");
        acrossTitle.getStyleClass().add("clue-heading");
        downTitle.getStyleClass().add("clue-heading");
        clues.getChildren().addAll(acrossTitle, across, downTitle, down);
        return clues;
    }

    // Clicking a crossing twice switches between its horizontal and vertical words.
    private void selectCell(int row, int col) {
        int across = findWord(row, col, "ACROSS");
        int down = findWord(row, col, "DOWN");
        int wordIndex = across;
        if (down >= 0 && row == lastRow && col == lastCol && selectedWord == across) {
            wordIndex = down;
        } else if (wordIndex < 0) {
            wordIndex = down;
        }
        lastRow = row;
        lastCol = col;
        if (wordIndex >= 0) selectWord(wordIndex, wordPosition(wordIndex, row, col));
    }

    // Returns the index of a word only if the cell lies within its requested direction.
    private int findWord(int row, int col, String direction) {
        for (int i = 0; i < crossword.words.size(); i++) {
            WordEntry word = crossword.words.get(i);
            if (!word.direction.equals(direction)) continue;
            if (direction.equals("ACROSS") && row == word.row
                    && col >= word.col && col < word.col + word.answer.length()) return i;
            if (direction.equals("DOWN") && col == word.col
                    && row >= word.row && row < word.row + word.answer.length()) return i;
        }
        return -1;
    }

    private int wordPosition(int index, int row, int col) {
        WordEntry word = crossword.words.get(index);
        return word.direction.equals("DOWN") ? row - word.row : col - word.col;
    }

    // Sets the active clue and cursor, then moves past any letters locked by solved crossings.
    private void selectWord(int index, int position) {
        selectedWord = index;
        cursorPosition = position;
        WordEntry word = crossword.words.get(index);
        status.setText((word.direction.equals("ACROSS") ? "Horizontal: " : "Vertical: ") + word.clue);
        moveToEditable(1);
    }

    // Ignores invalid input, fills the current cell, and sends an answer only when the word is complete.
    private void typeLetter(String character) {
        if (gameEnded || selectedWord < 0 || character.length() != 1
                || !Character.isLetter(character.charAt(0)) || !moveToEditable(1)) return;
        cells[cellRow()][cellCol()].setText(String.valueOf(Character.toUpperCase(character.charAt(0))));
        cursorPosition++;
        String answer = readWord();
        if (answer != null) {
            Message message = new Message("ANSWER");
            message.wordIndex = selectedWord;
            message.answer = answer;
            send.accept(message);
        }
        moveToEditable(1);
    }

    // Cells are non-editable so input can skip letters locked by solved crossings.
    private void handleKey(KeyEvent event) {
        if (event.getCode() == KeyCode.BACK_SPACE) {
            backspace();
            event.consume();
        } else if (event.getCode() == KeyCode.DELETE) {
            deleteLetter();
            event.consume();
        }
    }

    private void backspace() {
        if (gameEnded || selectedWord < 0) return;
        WordEntry word = crossword.words.get(selectedWord);
        // An empty cell moves the cursor back first; a filled cell is cleared in place.
        if (cursorPosition >= word.answer.length()) cursorPosition = word.answer.length() - 1;
        else if (cells[cellRow()][cellCol()].getText().isEmpty()) cursorPosition--;
        if (moveToEditable(-1)) cells[cellRow()][cellCol()].setText("");
    }

    private void deleteLetter() {
        if (!gameEnded && selectedWord >= 0 && moveToEditable(1)) {
            cells[cellRow()][cellCol()].setText("");
        }
    }

    // Searches in the requested direction until it finds an unlocked cell or reaches the word's end.
    private boolean moveToEditable(int direction) {
        WordEntry word = crossword.words.get(selectedWord);
        while (cursorPosition >= 0 && cursorPosition < word.answer.length()) {
            int row = cellRow();
            int col = cellCol();
            if (!locked[row][col]) {
                highlightCell(row, col);
                cells[row][col].requestFocus();
                return true;
            }
            cursorPosition += direction;
        }
        return false;
    }

    private int cellRow() {
        WordEntry word = crossword.words.get(selectedWord);
        return word.row + (word.direction.equals("DOWN") ? cursorPosition : 0);
    }

    private int cellCol() {
        WordEntry word = crossword.words.get(selectedWord);
        return word.col + (word.direction.equals("ACROSS") ? cursorPosition : 0);
    }

    private void highlightCell(int row, int col) {
        for (TextField[] line : cells) {
            for (TextField cell : line) {
                if (cell != null) cell.getStyleClass().remove("selected-cell");
            }
        }
        cells[row][col].getStyleClass().add("selected-cell");
    }

    // Reads letters in crossword order; null means the server should not check an incomplete word.
    private String readWord() {
        WordEntry word = crossword.words.get(selectedWord);
        StringBuilder answer = new StringBuilder();
        for (int i = 0; i < word.answer.length(); i++) {
            int row = word.row + (word.direction.equals("DOWN") ? i : 0);
            int col = word.col + (word.direction.equals("ACROSS") ? i : 0);
            String letter = cells[row][col].getText();
            if (letter.isEmpty()) return null;
            answer.append(letter);
        }
        return answer.toString();
    }

    private void lockWord(int index) {
        // Protect correct letters in crossing words from being changed later.
        WordEntry word = crossword.words.get(index);
        for (int i = 0; i < word.answer.length(); i++) {
            int row = word.row + (word.direction.equals("DOWN") ? i : 0);
            int col = word.col + (word.direction.equals("ACROSS") ? i : 0);
            locked[row][col] = true;
            cells[row][col].getStyleClass().add("locked-cell");
        }
    }
}
